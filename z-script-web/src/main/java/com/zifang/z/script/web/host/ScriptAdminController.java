package com.zifang.z.script.web.host;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zifang.util.core.meta.Result;
import com.zifang.z.meta.api.annotation.BizApi;
import com.zifang.z.meta.api.annotation.BizField;
import com.zifang.z.meta.api.annotation.BizParam;
import com.zifang.z.script.core.domain.entity.InvokeLogDO;
import com.zifang.z.script.core.domain.entity.Script;
import com.zifang.z.script.core.domain.service.InvokeLogService;
import com.zifang.z.script.core.domain.service.ScriptService;
import com.zifang.z.script.engine.ExecutionResult;
import com.zifang.z.script.engine.ScriptEngine;
import com.zifang.z.script.engine.ScriptMcpAdapter;
import jakarta.annotation.Resource;
import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 脚本中心控制台旁路，挂在 {@code /api/script-admin/**}。
 *
 * <p><b>为什么需要它</b>：z-script 自己的 {@code /api/script/**} 被它自家的
 * {@code ApiKeyAuthInterceptor} 拦着 —— 主壳把拦截射程钉在
 * {@code z.script.api-key.path-patterns=/api/script/**,...}（application.properties），
 * 于是浏览器侧无论带不带平台会话都只拿到
 * {@code 401 {"success":false,"errorCode":"MISSING_API_KEY"}}。
 * 那个 401 有两个后果：① 平台共享拦截器一度把它当成"会话过期" ⇒ 清 token 跳 /login
 * （一进 {@code /script/manage} 就被人踢下线）；② 拦截器在回 401 前先
 * {@code recordLog(..., 401, "MISSING_API_KEY")} 落库 ⇒ 每点一次管理页就往
 * {@code z_script_invoke_log} 写一条失败，成功率指标被"人点开页面"这件事本身污染。
 *
 * <p><b>走的是哪条形同 z-oss 的路</b>：不发凭证、不经 HTTP 回环，在同一个 JVM 内直接注入
 * z-script 的 {@link ScriptService} / {@link ScriptEngine} / {@link InvokeLogService}，
 * 鉴权换成平台自己的 SSO —— {@code sso.intercept-paths} 的 api 族整族覆盖，
 * 且 {@code /api/script-admin/**} 不在 {@code sso.exclude-paths} 里。
 *
 * <p><b>为什么前缀是 {@code script-admin} 而不是复用 {@code /api/script/*}</b>：
 * 主壳钉的 AK 拦截射程是 {@code /api/script/**} 族（另有 {@code /api/script-run/**}、
 * {@code /api/mock/**}、{@code /mock/**}、{@code /run/**}），换前缀就不落在它的名单里，
 * 也不用赌它的拦截器哪天改成 {@code /api/**}。
 *
 * <p><b>读写边界</b>：清单/详情/创建/更新/删除/执行/发布/复制都走这里，
 * RPA 工作台（z-team {@code /rpa/*}）是主要调用方。清单投影刻意不带 {@code sourceCode}；
 * 只有单条详情 {@code GET /scripts/{scriptCode}} 返回源码 —— 编辑页要用，
 * 而这条路径受平台 SSO 保护。控制台里的一次「运行」会补一条
 * {@code z_script_invoke_log}（appName=console），否则运行监控页永远是空的。
 */
@RestController
@RequestMapping("/api/script-admin")
public class ScriptAdminController {

    /** 控制台侧发起的执行在审计里的应用名，便于与 AK 调用区分。 */
    private static final String CONSOLE_APP = "console";

    @Resource
    private ScriptService scriptService;

    @Resource
    private ScriptEngine scriptEngine;

    @Resource
    private InvokeLogService invokeLogService;

    @Resource
    private ApplicationContext applicationContext;

    /**
     * 脚本清单（不含源码）。按 {@code id} 升序全量给出，不分页。
     */
    @GetMapping("/scripts")
    @BizApi(summary = "脚本清单（不含源码）。按 id 升序全量给出，不分页", description = "脚本清单（不含源码）。按 id 升序全量给出，不分页。", tags = { "z-opc" })
    public Result<List<Map<String, Object>>> scripts() {
        List<Script> rows = scriptService.lambdaQuery().orderByAsc(Script::getId).list();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Script s : rows) {
            out.add(project(s));
        }
        return Result.success(out);
    }

    /**
     * 单条脚本详情，含源码与 schema —— 编辑页用。
     */
    @GetMapping("/scripts/{scriptCode}")
    @BizApi(summary = "单条脚本详情，含源码与 schema —— 编辑页用", description = "单条脚本详情，含源码与 schema —— 编辑页用。", tags = { "z-opc" })
    public Result<Map<String, Object>> scriptDetail(@PathVariable @BizParam(name = "scriptCode", type = BizField.FieldType.STRING, description = "", position = BizParam.Position.PATH) String scriptCode) {
        Script script = scriptService.getByScriptCode(scriptCode);
        if (script == null) {
            return Result.fail("脚本不存在: " + scriptCode);
        }
        Map<String, Object> detail = project(script);
        detail.put("source_code", script.getSourceCode());
        detail.put("input_schema", script.getInputSchema());
        detail.put("output_schema", script.getOutputSchema());
        return Result.success(detail);
    }

    /**
     * 新建脚本。默认草稿态、{@code exposeAs=NONE}；置 HTTP/MCP 时同步生成对外路径与工具名。
     */
    @PostMapping("/scripts")
    @BizApi(summary = "新建脚本。默认草稿态、exposeAs=NONE；置 HTTP/MCP 时同步生成对外路径与工具名", description = "新建脚本。默认草稿态、exposeAs=NONE；置 HTTP/MCP 时同步生成对外路径与工具名。", tags = { "z-opc" })
    public Result<Map<String, Object>> create(@RequestBody @BizParam(name = "script", type = BizField.FieldType.STRING, description = "", position = BizParam.Position.BODY) Script script) {
        if (script.getScriptCode() == null || script.getScriptCode().trim().isEmpty()) {
            return Result.fail("scriptCode 不能为空");
        }
        if (scriptService.getByScriptCode(script.getScriptCode()) != null) {
            return Result.fail("脚本编码已存在: " + script.getScriptCode());
        }
        if (script.getExposeAs() == null) {
            script.setExposeAs("NONE");
        }
        if (script.getStatus() == null) {
            script.setStatus(0);
        }
        if (script.getVersion() == null) {
            script.setVersion("1.0.0");
        }
        applyExposePaths(script);
        boolean ok = scriptService.saveScript(script);
        return ok ? Result.success(project(script)) : Result.fail("创建失败");
    }

    /**
     * 按 scriptCode 更新脚本（只覆盖请求里给的字段）。
     */
    @PutMapping("/scripts/{scriptCode}")
    @BizApi(summary = "按 scriptCode 更新脚本（只覆盖请求里给的字段）", description = "按 scriptCode 更新脚本（只覆盖请求里给的字段）。", tags = { "z-opc" })
    public Result<Map<String, Object>> update(@PathVariable @BizParam(name = "scriptCode", type = BizField.FieldType.STRING, description = "", position = BizParam.Position.PATH) String scriptCode,
                                              @RequestBody @BizParam(name = "script", type = BizField.FieldType.STRING, description = "", position = BizParam.Position.BODY) Script script) {
        Script existing = scriptService.getByScriptCode(scriptCode);
        if (existing == null) {
            return Result.fail("脚本不存在: " + scriptCode);
        }
        script.setId(existing.getId());
        script.setScriptCode(scriptCode);
        boolean ok = scriptService.updateScript(script);
        if (!ok) {
            return Result.fail("更新失败");
        }
        Script updated = scriptService.getByScriptCode(scriptCode);
        Map<String, Object> detail = project(updated);
        detail.put("source_code", updated.getSourceCode());
        return Result.success(detail);
    }

    /**
     * 按 scriptCode 删除脚本。
     */
    @DeleteMapping("/scripts/{scriptCode}")
    @BizApi(summary = "按 scriptCode 删除脚本", description = "按 scriptCode 删除脚本。", tags = { "z-opc" })
    public Result<String> delete(@PathVariable @BizParam(name = "scriptCode", type = BizField.FieldType.STRING, description = "", position = BizParam.Position.PATH) String scriptCode) {
        return scriptService.deleteByScriptCode(scriptCode)
                ? Result.success("删除成功")
                : Result.fail("脚本不存在: " + scriptCode);
    }

    /**
     * 控制台执行脚本（ad-hoc）。执行结果落一条 invoke log，运行监控页据此可见。
     */
    @PostMapping("/scripts/{scriptCode}/run")
    @BizApi(summary = "控制台执行脚本（ad-hoc）。执行结果落一条 invoke log，运行监控页据此可见", description = "控制台执行脚本（ad-hoc）。执行结果落一条 invoke log，运行监控页据此可见。", tags = { "z-opc" })
    public Result<Map<String, Object>> run(@PathVariable @BizParam(name = "scriptCode", type = BizField.FieldType.STRING, description = "", position = BizParam.Position.PATH) String scriptCode,
                                           @RequestBody(required = false)
                                           @BizParam(name = "params", type = BizField.FieldType.JSON, description = "", position = BizParam.Position.BODY) Map<String, Object> params) {
        Script script = scriptService.getByScriptCode(scriptCode);
        if (script == null) {
            return Result.fail("脚本不存在: " + scriptCode);
        }
        long start = System.currentTimeMillis();
        ExecutionResult execResult = scriptEngine.execute(script, params);
        recordConsoleRun(script, execResult);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("success", execResult.isSuccess());
        data.put("data", execResult.getData());
        data.put("error_message", execResult.getErrorMessage());
        data.put("duration_ms", execResult.getDurationMs());
        data.put("total_ms", System.currentTimeMillis() - start);
        return execResult.isSuccess() ? Result.success(data) : Result.fail(execResult.getErrorMessage());
    }

    /**
     * 发布脚本：置 status=1 与 exposeAs，HTTP 路径统一收敛到 {@code /api/script-run/{code}}。
     */
    @PostMapping("/scripts/{scriptCode}/publish")
    @BizApi(summary = "发布脚本：置 status=1 与 exposeAs，HTTP 路径统一收敛到 /api/script-run/{code}", description = "发布脚本：置 status=1 与 exposeAs，HTTP 路径统一收敛到 /api/script-run/{code}。", tags = { "z-opc" })
    public Result<Map<String, Object>> publish(@PathVariable @BizParam(name = "scriptCode", type = BizField.FieldType.STRING, description = "", position = BizParam.Position.PATH) String scriptCode,
                                               @RequestParam(defaultValue = "HTTP")
                                               @BizParam(name = "exposeAs", type = BizField.FieldType.STRING, description = "", position = BizParam.Position.QUERY) String exposeAs) {
        Script script = scriptService.getByScriptCode(scriptCode);
        if (script == null) {
            return Result.fail("脚本不存在: " + scriptCode);
        }
        script.setExposeAs(exposeAs);
        script.setStatus(1);
        applyExposePaths(script);
        scriptService.updateScript(script);
        if ("MCP".equals(exposeAs) || "BOTH".equals(exposeAs)) {
            applicationContext.publishEvent(new ScriptMcpAdapter.ScriptPublishEvent(this, scriptCode));
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("http_path", script.getHttpPath());
        data.put("mcp_tool_name", script.getMcpToolName());
        return Result.success(data);
    }

    /**
     * 取消发布：status 归 0、exposeAs=NONE、清空对外路径，并注销 MCP tool。
     */
    @PostMapping("/scripts/{scriptCode}/unpublish")
    @BizApi(summary = "取消发布：status 归 0、exposeAs=NONE、清空对外路径，并注销 MCP tool", description = "取消发布：status 归 0、exposeAs=NONE、清空对外路径，并注销 MCP tool。", tags = { "z-opc" })
    public Result<String> unpublish(@PathVariable @BizParam(name = "scriptCode", type = BizField.FieldType.STRING, description = "", position = BizParam.Position.PATH) String scriptCode) {
        Script script = scriptService.getByScriptCode(scriptCode);
        if (script == null) {
            return Result.fail("脚本不存在: " + scriptCode);
        }
        script.setStatus(0);
        script.setExposeAs("NONE");
        script.setHttpPath(null);
        script.setMcpToolName(null);
        scriptService.updateScript(script);
        applicationContext.publishEvent(new ScriptMcpAdapter.ScriptUnpublishEvent(this, scriptCode));
        return Result.success("已取消发布");
    }

    /**
     * 复制脚本为草稿，编码自动加 {@code _copy_<时间戳>} 后缀。
     */
    @PostMapping("/scripts/{scriptCode}/copy")
    @BizApi(summary = "复制脚本为草稿，编码自动加 _copy_<时间戳> 后缀", description = "复制脚本为草稿，编码自动加 _copy_  后缀。", tags = { "z-opc" })
    public Result<Map<String, Object>> copy(@PathVariable @BizParam(name = "scriptCode", type = BizField.FieldType.STRING, description = "", position = BizParam.Position.PATH) String scriptCode) {
        Script src = scriptService.getByScriptCode(scriptCode);
        if (src == null) {
            return Result.fail("脚本不存在: " + scriptCode);
        }
        Script copy = new Script();
        copy.setScriptCode(scriptCode + "_copy_" + System.currentTimeMillis());
        copy.setScriptName(src.getScriptName() + " (副本)");
        copy.setDslType(src.getDslType());
        copy.setSourceCode(src.getSourceCode());
        copy.setOutputSchema(src.getOutputSchema());
        copy.setDescription(src.getDescription());
        copy.setExposeAs("NONE");
        copy.setStatus(0);
        copy.setVersion("1.0.0");
        return scriptService.saveScript(copy) ? Result.success(project(copy)) : Result.fail("复制失败");
    }

    /**
     * 调用日志分页（运行监控页）。
     */
    @GetMapping("/invoke-log/page")
    @BizApi(summary = "调用日志分页（运行监控页）", description = "调用日志分页（运行监控页）。", tags = { "z-opc" })
    public Result<Map<String, Object>> invokeLogPage(@RequestParam(required = false) @BizParam(name = "scriptCode", type = BizField.FieldType.STRING, description = "", position = BizParam.Position.QUERY) String scriptCode,
                                                     @RequestParam(required = false)
                                                     @BizParam(name = "success", type = BizField.FieldType.INTEGER, description = "", position = BizParam.Position.QUERY) Integer success,
                                                     @RequestParam(defaultValue = "1")
                                                     @BizParam(name = "current", type = BizField.FieldType.INTEGER, description = "", position = BizParam.Position.QUERY) int current,
                                                     @RequestParam(defaultValue = "20")
                                                     @BizParam(name = "size", type = BizField.FieldType.INTEGER, description = "", position = BizParam.Position.QUERY) int size) {
        IPage<InvokeLogDO> page = invokeLogService.queryByPage(null, scriptCode, success,
                Math.max(current, 1), Math.min(Math.max(size, 1), 200));
        List<Map<String, Object>> records = new ArrayList<>();
        for (InvokeLogDO log : page.getRecords()) {
            records.add(projectLog(log));
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("records", records);
        data.put("total", page.getTotal());
        data.put("current", page.getCurrent());
        data.put("size", page.getSize());
        return Result.success(data);
    }

    /**
     * 概览统计（卓越中心卡片）。{@code days} 决定统计窗口，默认当天。
     */
    @GetMapping("/summary")
    @BizApi(summary = "概览统计（卓越中心卡片）。days 决定统计窗口，默认当天", description = "概览统计（卓越中心卡片）。days 决定统计窗口，默认当天。", tags = { "z-opc" })
    public Result<Map<String, Object>> summary(@RequestParam(defaultValue = "1") @BizParam(name = "days", type = BizField.FieldType.INTEGER, description = "", position = BizParam.Position.QUERY) int days) {
        int window = Math.min(Math.max(days, 1), 90);
        Date since = Date.from(LocalDate.now().minusDays(window - 1L)
                .atStartOfDay(ZoneId.systemDefault()).toInstant());
        long scriptCount = scriptService.count();
        long onlineCount = scriptService.count(Wrappers.<Script>lambdaQuery().eq(Script::getStatus, 1));
        long runTotal = invokeLogService.count(Wrappers.<InvokeLogDO>lambdaQuery()
                .ge(InvokeLogDO::getInvokedAt, since));
        long runSuccess = invokeLogService.count(Wrappers.<InvokeLogDO>lambdaQuery()
                .ge(InvokeLogDO::getInvokedAt, since)
                .eq(InvokeLogDO::getInvokeStatus, 1));
        long runFailed = runTotal - runSuccess;
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("script_count", scriptCount);
        data.put("online_count", onlineCount);
        data.put("run_total_count", runTotal);
        data.put("run_success_count", runSuccess);
        data.put("run_failed_count", runFailed);
        data.put("success_rate", runTotal == 0 ? null
                : String.format("%.1f%%", runSuccess * 100.0 / runTotal));
        return Result.success(data);
    }

    private void applyExposePaths(Script script) {
        String exposeAs = script.getExposeAs();
        if ("HTTP".equals(exposeAs) || "BOTH".equals(exposeAs)) {
            script.setHttpPath("/api/script-run/" + script.getScriptCode());
        }
        if ("MCP".equals(exposeAs) || "BOTH".equals(exposeAs)) {
            script.setMcpToolName("script_" + script.getScriptCode());
        }
    }

    private void recordConsoleRun(Script script, ExecutionResult result) {
        try {
            InvokeLogDO log = new InvokeLogDO();
            log.setAppName(CONSOLE_APP);
            log.setScriptId(script.getId());
            log.setScriptCode(script.getScriptCode());
            log.setClientIp(CONSOLE_APP);
            log.setHttpMethod("POST");
            log.setPath("/api/script-admin/scripts/" + script.getScriptCode() + "/run");
            log.setSuccess(result.isSuccess() ? 1 : 0);
            log.setStatusCode(200);
            log.setCostMs(result.getDurationMs());
            log.setErrorMessage(result.getErrorMessage());
            invokeLogService.recordAsync(log);
        } catch (RuntimeException ignored) {
            // 审计失败不影响执行结果
        }
    }

    /**
     * 逐字段投影：只给清单页要的那几列，{@code sourceCode} / {@code inputSchema} /
     * {@code outputSchema} 一律不出 HTTP 边界。键名用 snake_case，与本仓其它管理面接口一致。
     */
    private Map<String, Object> project(Script s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", s.getId());
        m.put("script_code", s.getScriptCode());
        m.put("script_name", s.getScriptName());
        m.put("dsl_type", s.getDslType());
        m.put("expose_as", s.getExposeAs());
        m.put("http_path", s.getHttpPath());
        m.put("mcp_tool_name", s.getMcpToolName());
        m.put("version", s.getVersion());
        m.put("description", s.getDescription());
        m.put("status", s.getStatus());
        m.put("create_time", s.getCreateTime());
        m.put("update_time", s.getUpdateTime());
        return m;
    }

    private Map<String, Object> projectLog(InvokeLogDO log) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", log.getId());
        m.put("script_code", log.getScriptCode());
        m.put("app_name", log.getAppName());
        m.put("invoke_status", log.getInvokeStatus());
        m.put("http_status", log.getStatusCode());
        m.put("duration_ms", log.getCostMs());
        m.put("error_message", log.getErrorMessage());
        m.put("invoked_at", log.getInvokedAt());
        return m;
    }
}



