package com.zifang.z.script.engine;

import com.zifang.util.zlang.ZLang;
import com.zifang.util.zlang.ZLangException;
import com.zifang.util.zlang.ZMemoryProjectLoader;
import com.zifang.util.zlang.ZProject;
import com.zifang.util.zlang.ZProjectLoader;
import com.zifang.util.zlang.ZScriptFile;
import com.zifang.util.zlang.bytecode.ZChunk;
import com.zifang.util.zlang.bytecode.ZFunctionProto;
import com.zifang.util.zlang.vm.ZSession;
import com.zifang.util.zlang.vm.ZSessionLog;
import com.zifang.z.script.engine.sandbox.SandboxExecutor;
import com.zifang.z.script.engine.sandbox.ScriptTimeoutException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * ZLang 多文件工程引擎：消费 z-util-expr-zlang 的 {@link ZProjectLoader}（类 classloader 的工程维度加载器），
 * 为工程工作台提供分析（目录树 / 入口函数候选 / 依赖图 / 编译诊断）与运行（入口函数、日志归属、结构化错误、执行预算）。
 * <p>
 * 纯逻辑、不碰持久层与 Spring：文件集合以 路径→源码 的 Map 传入。
 */
public class ProjectEngine {

    public static final long DEFAULT_TIMEOUT_MS = 5000L;
    public static final long MAX_TIMEOUT_MS = 30000L;
    public static final long DEFAULT_MAX_STEPS = 500_000L;
    public static final int DEFAULT_MAX_DEPTH = 512;

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private final SandboxExecutor sandboxExecutor;
    private final long timeoutMs;
    private final long maxSteps;

    public ProjectEngine() {
        this(DEFAULT_TIMEOUT_MS, DEFAULT_MAX_STEPS);
    }

    public ProjectEngine(long timeoutMs, long maxSteps) {
        this.timeoutMs = timeoutMs <= 0 ? DEFAULT_TIMEOUT_MS : Math.min(timeoutMs, MAX_TIMEOUT_MS);
        this.maxSteps = maxSteps <= 0 ? DEFAULT_MAX_STEPS : maxSteps;
        this.sandboxExecutor = new SandboxExecutor(Math.max(2, Runtime.getRuntime().availableProcessors()));
    }

    /**
     * 分析工程：编译全部脚本并返回目录树、脚本文档、入口函数候选、依赖图与执行顺序；
     * 编译失败返回带 errorCode/script/line/hint 的结构化诊断。
     */
    public Map<String, Object> analyze(Map<String, String> files, String entrySpec) {
        try {
            ZProject project = loadProject(files, entrySpec, 0, 0);
            project.compile();
            Map<String, Object> out = new LinkedHashMap<>();
            describe(project, out);
            out.put("success", true);
            out.put("diagnostics", Collections.emptyList());
            return out;
        } catch (ZLangException e) {
            return failure("compile", e);
        } catch (IllegalArgumentException e) {
            return simpleFailure("compile", "E_PROJECT", e.getMessage());
        } catch (RuntimeException e) {
            return simpleFailure("compile", "E_RUNTIME", e.getMessage());
        }
    }

    /**
     * 运行工程入口（{@code path} 或 {@code path#function}），返回结果、会话日志、
     * 最终状态与耗时；编译错误/运行错误/超时均以结构化 Map 返回而不抛出。
     */
    public Map<String, Object> run(Map<String, String> files, String entrySpec,
                                   List<Object> args, long timeoutMillis, long maxSteps) {
        long start = System.currentTimeMillis();
        long effectiveTimeout = timeoutMillis <= 0 ? this.timeoutMs
                : Math.min(timeoutMillis, MAX_TIMEOUT_MS);
        long effectiveSteps = maxSteps <= 0 ? this.maxSteps : maxSteps;
        @SuppressWarnings("unchecked")
        ZSession[] holder = new ZSession[1];
        try {
            Object value = sandboxExecutor.execute(() -> {
                ZProject project = loadProject(files, entrySpec, effectiveSteps, effectiveTimeout);
                project.compile();
                ZLang lang = project.lang();
                List<Object> actualArgs = args == null ? Collections.emptyList() : args;
                if (project.entryFunction() != null) {
                    lang.entryFunction(project.entryFunction(), actualArgs.toArray());
                } else if (!actualArgs.isEmpty()) {
                    throw ZLangException.of("E_PROJECT", "未指定入口函数，不能传入运行参数", -1);
                }
                ZSession session = lang.session();
                holder[0] = session;
                Object result = session.run();
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("success", true);
                out.put("phase", "run");
                out.put("entry", project.entrySpec());
                out.put("entryPath", project.entryPath());
                out.put("entryFunction", project.entryFunction());
                out.put("result", result);
                out.put("resultType", result == null ? "null" : result.getClass().getSimpleName());
                out.put("resultText", String.valueOf(result));
                out.put("logs", logsOf(session));
                out.put("status", session.status().name());
                out.put("durationMs", System.currentTimeMillis() - start);
                out.put("diagnostics", Collections.emptyList());
                return out;
            }, effectiveTimeout);
            @SuppressWarnings("unchecked")
            Map<String, Object> out = (Map<String, Object>) value;
            return out;
        } catch (ScriptTimeoutException e) {
            return runFailure("timeout", "E_TIMEOUT", e.getMessage(), null, holder[0], start);
        } catch (ZLangException e) {
            String phase = holder[0] != null ? "runtime" : "compile";
            return runFailure(phase, e.code(), rawMessage(e), e, holder[0], start);
        } catch (IllegalArgumentException e) {
            return runFailure("compile", "E_PROJECT", e.getMessage(), null, holder[0], start);
        } catch (RuntimeException e) {
            String phase = holder[0] != null ? "runtime" : "compile";
            return runFailure(phase, "E_RUNTIME", e.getMessage(), null, holder[0], start);
        }
    }

    // ---------------------------------------------------------------- 内部

    private ZProject loadProject(Map<String, String> files, String entrySpec,
                                 long maxSteps, long timeoutMillis) {
        if (files == null || files.isEmpty()) {
            throw ZLangException.of("E_PROJECT", "工程内没有脚本文件", -1);
        }
        ZMemoryProjectLoader loader = ZProjectLoader.memory();
        boolean hasScript = false;
        for (Map.Entry<String, String> entry : files.entrySet()) {
            String path = entry.getKey();
            if (path == null || path.trim().isEmpty()) {
                continue;
            }
            String trimmed = path.trim();
            if (trimmed.endsWith(".zs") || trimmed.endsWith(".zlang")) {
                hasScript = true;
            }
            loader.file(trimmed, entry.getValue() == null ? "" : entry.getValue());
        }
        if (!hasScript) {
            throw ZLangException.of("E_PROJECT", "工程内没有 .zs/.zlang 脚本文件", -1);
        }
        if (entrySpec != null && !entrySpec.trim().isEmpty()) {
            loader.entry(entrySpec.trim());
        }
        loader.maxSteps(maxSteps).maxDepth(DEFAULT_MAX_DEPTH).timeoutMillis(timeoutMillis);
        return loader.load();
    }

    private void describe(ZProject project, Map<String, Object> out) {
        String entryPath = project.entryPath();
        String entryFunction = project.entryFunction();
        out.put("entry", project.entrySpec());
        out.put("entryPath", entryPath);
        out.put("entryFunction", entryFunction);
        out.put("tree", project.tree().toMap());
        out.put("dependencies", project.dependencies());
        out.put("imports", project.imports());
        out.put("executionOrder", project.executionOrder());

        List<Map<String, Object>> functions = new ArrayList<>();
        List<String> entryCandidates = new ArrayList<>();
        for (String path : project.scripts()) {
            ZChunk chunk = project.chunk(path);
            if (chunk == null) {
                continue;
            }
            for (Object constant : chunk.constants) {
                if (!(constant instanceof ZFunctionProto)) {
                    continue;
                }
                ZFunctionProto proto = (ZFunctionProto) constant;
                String name = proto.name;
                if (name == null || name.isEmpty()) {
                    continue;
                }
                boolean candidate = IDENTIFIER.matcher(name).matches();
                boolean isEntry = candidate && path.equals(entryPath)
                        && entryFunction != null && entryFunction.equals(name);
                Map<String, Object> fn = new LinkedHashMap<>();
                fn.put("script", path);
                fn.put("name", name);
                fn.put("params", new ArrayList<>(proto.params));
                fn.put("arity", proto.params.size());
                fn.put("line", proto.line);
                fn.put("entryCandidate", candidate);
                fn.put("isEntry", isEntry);
                functions.add(fn);
                if (candidate) {
                    entryCandidates.add(path + "#" + name);
                }
            }
        }
        out.put("functions", functions);
        out.put("entryCandidates", entryCandidates);

        List<Map<String, Object>> scripts = new ArrayList<>();
        for (ZScriptFile file : project.tree().allScripts()) {
            Map<String, Object> item = new LinkedHashMap<>(file.toMap());
            item.put("imports", project.imports().getOrDefault(file.path(), Collections.emptyList()));
            item.put("dependencies", project.dependencies().getOrDefault(file.path(), Collections.emptyList()));
            ZChunk chunk = project.chunk(file.path());
            item.put("instructions", chunk == null ? 0 : chunk.code.size());
            item.put("exports", chunk == null ? 0 : chunk.exports.size());
            scripts.add(item);
        }
        out.put("scripts", scripts);
    }

    private Map<String, Object> failure(String phase, ZLangException e) {
        String code = e.code() == null || e.code().isEmpty()
                ? ("compile".equals(phase) ? "E_COMPILE" : "E_RUNTIME") : e.code();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("success", false);
        out.put("phase", phase);
        out.put("errorCode", code);
        out.put("errorMessage", rawMessage(e));
        out.put("script", e.script());
        out.put("line", e.line());
        out.put("function", e.function());
        out.put("hint", e.hint());
        out.put("stack", e.stack());
        out.put("diagnostics", diagnostic(code, rawMessage(e), e.script(), e.line(), e.hint()));
        return out;
    }

    private Map<String, Object> simpleFailure(String phase, String code, String message) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("success", false);
        out.put("phase", phase);
        out.put("errorCode", code);
        out.put("errorMessage", message);
        out.put("script", null);
        out.put("line", -1);
        out.put("function", null);
        out.put("hint", null);
        out.put("stack", null);
        out.put("diagnostics", diagnostic(code, message, null, -1, null));
        return out;
    }

    private Map<String, Object> runFailure(String phase, String errorCode, String message,
                                           ZLangException e, ZSession session, long start) {
        Map<String, Object> out = new LinkedHashMap<>();
        String code = errorCode == null || errorCode.isEmpty() ? "E_RUNTIME" : errorCode;
        out.put("success", false);
        out.put("phase", phase);
        out.put("errorCode", code);
        out.put("errorMessage", message);
        out.put("script", e == null ? null : e.script());
        out.put("line", e == null ? -1 : e.line());
        out.put("function", e == null ? null : e.function());
        out.put("hint", e == null ? null : e.hint());
        out.put("stack", e == null ? null : e.stack());
        out.put("status", "FAILED");
        out.put("logs", session == null ? Collections.emptyList() : logsOf(session));
        out.put("durationMs", System.currentTimeMillis() - start);
        out.put("diagnostics", diagnostic(code, message,
                e == null ? null : e.script(), e == null ? -1 : e.line(),
                e == null ? null : e.hint()));
        return out;
    }

    private static List<Map<String, Object>> logsOf(ZSession session) {
        List<Map<String, Object>> logs = new ArrayList<>();
        for (ZSessionLog log : session.logs()) {
            logs.add(log.toMap());
        }
        return logs;
    }

    private static List<Map<String, Object>> diagnostic(String code, String message,
                                                        String script, int line, String hint) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("severity", "error");
        item.put("code", code);
        item.put("script", script);
        item.put("line", line);
        item.put("message", message);
        item.put("hint", hint);
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(item);
        return list;
    }

    private static String rawMessage(ZLangException e) {
        String message = e.rawMessage();
        if (message == null || message.isEmpty()) {
            message = e.getMessage();
        }
        return message;
    }
}
