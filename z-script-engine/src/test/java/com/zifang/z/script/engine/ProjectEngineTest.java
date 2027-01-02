package com.zifang.z.script.engine;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ZLang 多文件工程引擎：目录树/入口函数候选/依赖图分析、入口参数运行、日志脚本归属、
 * 编译与运行结构化诊断、执行预算中断、无入口函数时按顶层脚本执行。
 */
public class ProjectEngineTest {

    private final ProjectEngine engine = new ProjectEngine(3000, 200_000);

    private static Map<String, String> files(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }

    @SuppressWarnings("unchecked")
    private static List<String> paths(Object tree) {
        List<String> out = new ArrayList<>();
        collectPaths((Map<String, Object>) tree, out);
        return out;
    }

    @SuppressWarnings("unchecked")
    private static void collectPaths(Map<String, Object> folder, List<String> out) {
        for (Map<String, Object> script : (List<Map<String, Object>>) folder.get("scripts")) {
            out.add(String.valueOf(script.get("path")));
        }
        for (Map<String, Object> child : (List<Map<String, Object>>) folder.get("folders")) {
            collectPaths(child, out);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> function(Map<String, Object> analysis, String name) {
        for (Map<String, Object> fn : (List<Map<String, Object>>) analysis.get("functions")) {
            if (name.equals(fn.get("name"))) {
                return fn;
            }
        }
        return null;
    }

    @Test
    @SuppressWarnings("unchecked")
    public void analyzeListsTreeEntryCandidatesFunctionsAndDependencies() {
        Map<String, String> files = files(
                "main.zs", """
                        import { add } from math
                        fn main(x) {
                          print(add(x, 1))
                          return add(x, 2)
                        }
                        main(1)
                        """,
                "lib/math.zs", "export fn add(a, b) {\n  return a + b\n}\n");

        Map<String, Object> analysis = engine.analyze(files, "main.zs#main");

        assertEquals(true, analysis.get("success"), String.valueOf(analysis));
        assertEquals("main.zs#main", analysis.get("entry"));
        assertEquals("main.zs", analysis.get("entryPath"));
        assertEquals("main", analysis.get("entryFunction"));
        assertTrue(paths(analysis.get("tree")).containsAll(List.of("main.zs", "lib/math.zs")));
        assertTrue(((List<String>) analysis.get("entryCandidates")).containsAll(
                List.of("main.zs#main", "lib/math.zs#add")));

        Map<String, Object> mainFn = function(analysis, "main");
        assertNotNull(mainFn);
        assertEquals("main.zs", mainFn.get("script"));
        assertEquals(List.of("x"), mainFn.get("params"));
        assertEquals(true, mainFn.get("isEntry"));
        Map<String, Object> addFn = function(analysis, "add");
        assertNotNull(addFn);
        assertEquals("lib/math.zs", addFn.get("script"));
        assertEquals(List.of("a", "b"), addFn.get("params"));

        Map<String, List<String>> deps = (Map<String, List<String>>) analysis.get("dependencies");
        assertEquals(List.of("lib/math.zs"), deps.get("main.zs"));
        assertEquals(List.of("lib/math.zs", "main.zs"), analysis.get("executionOrder"));
        assertEquals(2, ((List<?>) analysis.get("scripts")).size());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void runMultiFileProjectWithEntryArgsAndScriptAttributedLogs() {
        Map<String, String> files = files(
                "lib/math.zs", "export fn add(a, b) {\n  return a + b\n}\n",
                "app/cli.zs", """
                        import { add } from math
                        print("boot")
                        fn main(env, count) {
                          total = add(count, 4)
                          print("sum=" + total)
                          return env + ":" + total
                        }
                        """);

        Map<String, Object> result = engine.run(files, "app/cli.zs#main",
                List.of("prod", 3), 3000, 200_000);

        assertEquals(true, result.get("success"), String.valueOf(result));
        assertEquals("prod:7", result.get("result"));
        assertEquals("prod:7", result.get("resultText"));
        assertEquals("app/cli.zs", result.get("entryPath"));
        assertEquals("main", result.get("entryFunction"));
        assertEquals("FINISHED", result.get("status"));

        List<Map<String, Object>> logs = (List<Map<String, Object>>) result.get("logs");
        assertTrue(logs.stream().anyMatch(l -> "boot".equals(l.get("message"))
                && "app/cli.zs".equals(l.get("script"))), String.valueOf(logs));
        assertTrue(logs.stream().anyMatch(l -> "sum=7".equals(l.get("message"))
                && "app/cli.zs".equals(l.get("script")) && ((Number) l.get("line")).intValue() == 5),
                String.valueOf(logs));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void compileFailuresReturnStructuredDiagnostics() {
        Map<String, Object> badSyntax = engine.analyze(
                files("main.zs", "fn main( { return 1 }\n"), "main.zs#main");
        assertEquals(false, badSyntax.get("success"));
        assertEquals("compile", badSyntax.get("phase"));
        assertNotNull(badSyntax.get("errorCode"));
        assertEquals("main.zs", badSyntax.get("script"));
        assertTrue(((Number) badSyntax.get("line")).intValue() >= 1, String.valueOf(badSyntax));
        List<Map<String, Object>> diagnostics = (List<Map<String, Object>>) badSyntax.get("diagnostics");
        assertEquals(1, diagnostics.size());
        assertEquals("error", diagnostics.get(0).get("severity"));
        assertEquals("main.zs", diagnostics.get(0).get("script"));

        Map<String, Object> missingEntry = engine.analyze(
                files("main.zs", "fn main() { return 1 }\n"), "nope.zs#main");
        assertEquals(false, missingEntry.get("success"));
        assertEquals("E_PROJECT", missingEntry.get("errorCode"));
        assertTrue(String.valueOf(missingEntry.get("errorMessage")).contains("入口脚本未找到"),
                String.valueOf(missingEntry));

        Map<String, Object> missingFn = engine.analyze(
                files("main.zs", "fn main() { return 1 }\n"), "main.zs#nope");
        assertEquals(false, missingFn.get("success"));
        assertEquals("E_PROJECT", missingFn.get("errorCode"));
        assertTrue(String.valueOf(missingFn.get("errorMessage")).contains("入口函数未找到"),
                String.valueOf(missingFn));

        Map<String, Object> empty = engine.analyze(Collections.emptyMap(), null);
        assertEquals(false, empty.get("success"));
        assertEquals("E_PROJECT", empty.get("errorCode"));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void runtimeFailureKeepsScriptAttributionAndCollectedLogs() {
        Map<String, String> files = files(
                "lib/math.zs", "export fn fail() {\n  throw \"boom\"\n}\n",
                "app/main.zs", """
                        import { fail } from math
                        fn main() {
                          print("before")
                          fail()
                          return 1
                        }
                        """);

        Map<String, Object> result = engine.run(files, "app/main.zs#main",
                Collections.emptyList(), 3000, 200_000);

        assertEquals(false, result.get("success"));
        assertEquals("runtime", result.get("phase"));
        assertNotNull(result.get("errorCode"));
        assertTrue(String.valueOf(result.get("errorMessage")).contains("boom"), String.valueOf(result));
        assertEquals("lib/math.zs", result.get("script"));
        assertTrue(((Number) result.get("line")).intValue() >= 1, String.valueOf(result));
        assertFalse(((List<?>) result.get("diagnostics")).isEmpty());

        List<Map<String, Object>> logs = (List<Map<String, Object>>) result.get("logs");
        assertTrue(logs.stream().anyMatch(l -> "before".equals(l.get("message"))
                && "app/main.zs".equals(l.get("script"))), String.valueOf(logs));
        assertTrue(logs.stream().anyMatch(l -> "error".equals(l.get("level"))), String.valueOf(logs));
    }

    @Test
    public void executionBudgetStopsRunawayScriptQuickly() {
        Map<String, String> files = files("main.zs", """
                fn main() {
                  total = 0
                  while true {
                    total = total + 1
                  }
                  return total
                }
                """);
        long start = System.currentTimeMillis();
        Map<String, Object> result = engine.run(files, "main.zs#main",
                Collections.emptyList(), 2000, 5000);
        long elapsed = System.currentTimeMillis() - start;

        assertEquals(false, result.get("success"), String.valueOf(result));
        String code = String.valueOf(result.get("errorCode"));
        assertTrue("E_LIMIT".equals(code) || "E_TIMEOUT".equals(code),
                "expected budget error, got " + result);
        assertTrue(elapsed < 2500, "runaway script should stop within budget, took " + elapsed + "ms");
        assertFalse(((List<?>) result.get("diagnostics")).isEmpty());
    }

    @Test
    public void runWithoutEntryFunctionExecutesTopLevelScript() {
        Map<String, String> files = files("main.zs", "print(\"hi\")\n40 + 2\n");
        Map<String, Object> result = engine.run(files, null, Collections.emptyList(), 3000, 200_000);

        assertEquals(true, result.get("success"), String.valueOf(result));
        assertEquals(42, result.get("result"));
        assertEquals("main.zs", result.get("entryPath"));
        assertEquals(null, result.get("entryFunction"));
        assertTrue(((List<?>) result.get("logs")).size() >= 1);
    }
}
