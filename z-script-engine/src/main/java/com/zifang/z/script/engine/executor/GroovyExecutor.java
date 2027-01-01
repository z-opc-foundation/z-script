package com.zifang.z.script.engine.executor;

import groovy.lang.Binding;
import groovy.lang.GroovyShell;

import java.util.Map;

/**
 * 裸 Groovy 执行器（非沙箱回退路径）：每次执行独立 Binding + GroovyShell，避免跨脚本串值。
 */
public class GroovyExecutor {

    public Object eval(String script, Map<String, Object> variables) {
        Binding binding = new Binding();
        if (variables != null) {
            for (Map.Entry<String, Object> entry : variables.entrySet()) {
                binding.setVariable(entry.getKey(), entry.getValue());
            }
        }
        GroovyShell shell = new GroovyShell(
                Thread.currentThread().getContextClassLoader(), binding);
        try {
            return shell.evaluate(script);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Failed to evaluate Groovy script: " + e.getMessage(), e);
        }
    }
}
