package com.zifang.z.script.web.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zifang.util.core.meta.Result;
import com.zifang.z.meta.api.annotation.BizApi;
import com.zifang.z.script.core.domain.entity.ScriptProjectDO;
import com.zifang.z.script.core.domain.service.ScriptProjectService;
import com.zifang.z.script.engine.ProjectEngine;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * ZLang 多文件工程工作台 Controller。
 * <p>
 * 路径: /api/script/project。一个工程保存 files_json（路径→源码）与入口声明 entrySpec，
 * 编译/运行委托 {@link ProjectEngine}（z-util-expr-zlang 的 ZProjectLoader 内存加载器）。
 */
@BizApi(tags = { "工程工作台" })
@RestController
@RequestMapping("/api/script/project")
public class ProjectController {

    private static final Pattern PROJECT_CODE = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,63}");
    private static final String DEFAULT_MAIN = "main.zs";
    private static final String DEFAULT_GREETING = "lib/greeting.zs";

    @Resource
    private ScriptProjectService projectService;

    private final ProjectEngine projectEngine = new ProjectEngine();
    private final ObjectMapper objectMapper = new ObjectMapper();

    // ---------------------------------------------------------------- 工程 CRUD

    @GetMapping("/list")
    @BizApi(summary = "工程列表", description = "列出全部 ZLang 工程（摘要，不含源码）", tags = { "z-script" })
    public Result<List<Map<String, Object>>> list() {
        List<Map<String, Object>> items = new ArrayList<>();
        for (ScriptProjectDO project : projectService.listProjects()) {
            items.add(summary(project));
        }
        return Result.success(items);
    }

    @GetMapping("/{projectCode}")
    @BizApi(summary = "工程详情", description = "工程元数据 + 全部文件源码 + 编译分析（树/函数/依赖/诊断）", tags = { "z-script" })
    public Result<Map<String, Object>> detail(@PathVariable String projectCode) {
        ScriptProjectDO project = projectService.getByProjectCode(projectCode);
        if (project == null) {
            return Result.<Map<String, Object>>fail("工程不存在: " + projectCode).code(404);
        }
        return Result.success(detailOf(project));
    }

    @PostMapping
    @BizApi(summary = "创建工程", description = "创建 ZLang 工程；未提供 files 时生成多文件示例模板", tags = { "z-script" })
    public Result<Map<String, Object>> create(
            @RequestBody Map<String, Object> body,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {
        if (body == null) {
            body = Collections.emptyMap();
        }
        String projectName = str(body.get("projectName"));
        if (projectName == null || projectName.trim().isEmpty()) {
            projectName = "未命名工程";
        }
        String projectCode = str(body.get("projectCode"));
        if (projectCode != null && !projectCode.trim().isEmpty()) {
            projectCode = projectCode.trim();
            if (!PROJECT_CODE.matcher(projectCode).matches()) {
                return Result.<Map<String, Object>>fail("工程编码只能包含字母/数字/-/_，长度 1-64").code(400);
            }
            if (projectService.getByProjectCode(projectCode) != null) {
                return Result.<Map<String, Object>>fail("工程编码已存在: " + projectCode).code(400);
            }
        } else {
            projectCode = "proj-" + Long.toString(System.currentTimeMillis(), 36);
        }

        Map<String, String> files = filesFromBody(body);
        if (files.isEmpty()) {
            files = defaultFiles();
        } else {
            String invalid = validateFiles(files);
            if (invalid != null) {
                return Result.<Map<String, Object>>fail(invalid).code(400);
            }
        }
        String entrySpec = str(body.get("entrySpec"));
        if (entrySpec == null || entrySpec.trim().isEmpty()) {
            entrySpec = files.containsKey(DEFAULT_MAIN) ? DEFAULT_MAIN + "#main" : null;
        }

        Date now = new Date();
        ScriptProjectDO project = new ScriptProjectDO();
        project.setProjectCode(projectCode);
        project.setProjectName(projectName.trim());
        project.setDescription(str(body.get("description")));
        project.setEntrySpec(entrySpec);
        project.setFilesJson(serializeFiles(files));
        project.setCreatorId(userId == null ? "anonymous" : userId);
        project.setTenantCode("default");
        project.setDeleted(0);
        project.setCreateTime(now);
        project.setUpdateTime(now);
        projectService.saveProject(project);
        return Result.success(detailOf(project));
    }

    @PutMapping("/{projectCode}")
    @BizApi(summary = "更新工程", description = "局部更新名称/描述/入口声明/文件集合", tags = { "z-script" })
    public Result<Map<String, Object>> update(@PathVariable String projectCode,
                                              @RequestBody Map<String, Object> body) {
        ScriptProjectDO project = projectService.getByProjectCode(projectCode);
        if (project == null) {
            return Result.<Map<String, Object>>fail("工程不存在: " + projectCode).code(404);
        }
        if (body == null) {
            body = Collections.emptyMap();
        }
        if (body.containsKey("projectName")) {
            String name = str(body.get("projectName"));
            if (name != null && !name.trim().isEmpty()) {
                project.setProjectName(name.trim());
            }
        }
        if (body.containsKey("description")) {
            project.setDescription(str(body.get("description")));
        }
        if (body.containsKey("entrySpec")) {
            project.setEntrySpec(str(body.get("entrySpec")));
        }
        if (body.containsKey("files")) {
            Map<String, String> files = toStringMap(body.get("files"));
            if (files.isEmpty()) {
                return Result.<Map<String, Object>>fail("工程至少保留一个脚本文件").code(400);
            }
            String invalid = validateFiles(files);
            if (invalid != null) {
                return Result.<Map<String, Object>>fail(invalid).code(400);
            }
            project.setFilesJson(serializeFiles(files));
        }
        project.setUpdateTime(new Date());
        projectService.updateProject(project);
        return Result.success(detailOf(project));
    }

    @DeleteMapping("/{projectCode}")
    @BizApi(summary = "删除工程", description = "逻辑删除工程", tags = { "z-script" })
    public Result<Boolean> delete(@PathVariable String projectCode) {
        boolean removed = projectService.deleteByProjectCode(projectCode);
        if (!removed) {
            return Result.<Boolean>fail("工程不存在: " + projectCode).code(404);
        }
        return Result.success(true);
    }

    // ---------------------------------------------------------------- 文件级操作

    @PutMapping("/{projectCode}/file")
    @BizApi(summary = "保存单个文件", description = "新增或覆盖工程内一个 .zs/.zlang 文件", tags = { "z-script" })
    public Result<Map<String, Object>> upsertFile(@PathVariable String projectCode,
                                                  @RequestBody Map<String, Object> body) {
        ScriptProjectDO project = projectService.getByProjectCode(projectCode);
        if (project == null) {
            return Result.<Map<String, Object>>fail("工程不存在: " + projectCode).code(404);
        }
        String path = normalizePath(str(body == null ? null : body.get("path")));
        String invalid = validatePath(path);
        if (invalid != null) {
            return Result.<Map<String, Object>>fail(invalid).code(400);
        }
        Map<String, String> files = readFiles(project);
        files.put(path, body.get("source") == null ? "" : String.valueOf(body.get("source")));
        project.setFilesJson(serializeFiles(files));
        project.setUpdateTime(new Date());
        projectService.updateProject(project);
        return Result.success(detailOf(project));
    }

    @DeleteMapping("/{projectCode}/file")
    @BizApi(summary = "删除文件", description = "删除工程内一个脚本文件（工程至少保留一个文件）", tags = { "z-script" })
    public Result<Map<String, Object>> deleteFile(@PathVariable String projectCode,
                                                  @RequestParam String path) {
        ScriptProjectDO project = projectService.getByProjectCode(projectCode);
        if (project == null) {
            return Result.<Map<String, Object>>fail("工程不存在: " + projectCode).code(404);
        }
        String normalized = normalizePath(path);
        Map<String, String> files = readFiles(project);
        if (!files.containsKey(normalized)) {
            return Result.<Map<String, Object>>fail("文件不存在: " + normalized).code(404);
        }
        if (files.size() <= 1) {
            return Result.<Map<String, Object>>fail("工程至少保留一个脚本文件").code(400);
        }
        files.remove(normalized);
        project.setFilesJson(serializeFiles(files));
        project.setUpdateTime(new Date());
        projectService.updateProject(project);
        return Result.success(detailOf(project));
    }

    // ---------------------------------------------------------------- 分析与运行

    @PostMapping("/analyze")
    @BizApi(summary = "分析文件集合", description = "不经持久层直接编译分析 文件集合（路径→源码），返回树/函数/依赖/诊断", tags = { "z-script" })
    public Result<Map<String, Object>> analyze(@RequestBody Map<String, Object> body) {
        Map<String, String> files = toStringMap(body == null ? null : body.get("files"));
        String entrySpec = str(body == null ? null : body.get("entrySpec"));
        return Result.success(projectEngine.analyze(files, entrySpec));
    }

    @PostMapping("/{projectCode}/run")
    @BizApi(summary = "运行工程", description = "按入口声明（path 或 path#function）执行工程，返回结果/日志/结构化诊断", tags = { "z-script" })
    public Result<Map<String, Object>> run(@PathVariable String projectCode,
                                           @RequestBody(required = false) Map<String, Object> body) {
        ScriptProjectDO project = projectService.getByProjectCode(projectCode);
        if (project == null) {
            return Result.<Map<String, Object>>fail("工程不存在: " + projectCode).code(404);
        }
        if (body == null) {
            body = Collections.emptyMap();
        }
        String entrySpec = str(body.get("entrySpec"));
        if (entrySpec == null || entrySpec.trim().isEmpty()) {
            entrySpec = project.getEntrySpec();
        }
        List<Object> args = new ArrayList<>();
        Object rawArgs = body.get("args");
        if (rawArgs instanceof List) {
            args.addAll((List<?>) rawArgs);
        }
        long timeoutMillis = longValue(body.get("timeoutMillis"), 0L);
        long maxSteps = longValue(body.get("maxSteps"), 0L);
        Map<String, Object> result = projectEngine.run(readFiles(project), entrySpec, args,
                timeoutMillis, maxSteps);
        return Result.success(result);
    }

    // ---------------------------------------------------------------- 辅助

    private Map<String, Object> detailOf(ScriptProjectDO project) {
        Map<String, String> files = readFiles(project);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("project", summary(project));
        out.put("files", files);
        out.put("fileCount", files.size());
        out.put("analysis", projectEngine.analyze(files, project.getEntrySpec()));
        return out;
    }

    private Map<String, Object> summary(ScriptProjectDO project) {
        Map<String, String> files = readFiles(project);
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", project.getId());
        item.put("projectCode", project.getProjectCode());
        item.put("projectName", project.getProjectName());
        item.put("description", project.getDescription());
        item.put("entrySpec", project.getEntrySpec());
        item.put("creatorId", project.getCreatorId());
        item.put("createTime", project.getCreateTime());
        item.put("updateTime", project.getUpdateTime());
        item.put("fileCount", files.size());
        return item;
    }

    private Map<String, String> readFiles(ScriptProjectDO project) {
        String json = project.getFilesJson();
        if (json == null || json.trim().isEmpty()) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, String> parsed = objectMapper.readValue(json,
                    new TypeReference<LinkedHashMap<String, String>>() {
                    });
            return parsed == null ? new LinkedHashMap<>() : parsed;
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private String serializeFiles(Map<String, String> files) {
        try {
            return objectMapper.writeValueAsString(files);
        } catch (Exception e) {
            throw new IllegalArgumentException("工程文件 JSON 序列化失败: " + e.getMessage(), e);
        }
    }

    private Map<String, String> filesFromBody(Map<String, Object> body) {
        Map<String, String> files = toStringMap(body.get("files"));
        Map<String, String> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : files.entrySet()) {
            String path = normalizePath(entry.getKey());
            if (path != null && !path.isEmpty()) {
                normalized.put(path, entry.getValue());
            }
        }
        return normalized;
    }

    private static Map<String, String> toStringMap(Object raw) {
        Map<String, String> out = new LinkedHashMap<>();
        if (raw instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) raw).entrySet()) {
                if (entry.getKey() == null) {
                    continue;
                }
                out.put(String.valueOf(entry.getKey()),
                        entry.getValue() == null ? "" : String.valueOf(entry.getValue()));
            }
        }
        return out;
    }

    private static Map<String, String> defaultFiles() {
        Map<String, String> files = new LinkedHashMap<>();
        files.put(DEFAULT_MAIN, """
                import { greet } from greeting

                fn main(name) {
                  message = greet(name)
                  print(message)
                  return message
                }

                main("ZScript")
                """);
        files.put(DEFAULT_GREETING, """
                export fn greet(name) {
                  return "Hello, " + name + "! Welcome to ZScript project."
                }
                """);
        return files;
    }

    private static String validateFiles(Map<String, String> files) {
        for (String path : files.keySet()) {
            String invalid = validatePath(normalizePath(path));
            if (invalid != null) {
                return invalid;
            }
        }
        return null;
    }

    private static String validatePath(String path) {
        if (path == null || path.isEmpty()) {
            return "文件路径不能为空";
        }
        if (path.startsWith("/") || path.contains("\\")) {
            return "文件路径必须为工程内相对路径（/ 分隔）: " + path;
        }
        for (String segment : path.split("/")) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
                return "非法文件路径: " + path;
            }
        }
        if (!path.endsWith(".zs") && !path.endsWith(".zlang")) {
            return "仅支持 .zs / .zlang 脚本文件: " + path;
        }
        return null;
    }

    private static String normalizePath(String path) {
        if (path == null) {
            return null;
        }
        String p = path.trim().replace('\\', '/');
        while (p.startsWith("./")) {
            p = p.substring(2);
        }
        while (p.startsWith("/")) {
            p = p.substring(1);
        }
        return p;
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static long longValue(Object value, long fallback) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        if (value != null) {
            try {
                return Long.parseLong(String.valueOf(value).trim());
            } catch (NumberFormatException ignore) {
                return fallback;
            }
        }
        return fallback;
    }
}
