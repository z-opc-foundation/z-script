package com.zifang.z.script.engine.sandbox;

import com.zifang.util.zlang.ZEvaluator;
import com.zifang.util.zlang.ZLangException;

import java.util.Map;

/**
 * ZLang 表达式沙箱 (D03 · FEATURE055)。
 * <p>
 * 以 {@code hostAccess=false} 走 ZLang 表达式模式：结构上<b>禁止</b>
 * <ul>
 *   <li>类型引用与未知函数调用（{@code T(java.lang.Runtime)}）；</li>
 *   <li>构造器（{@code new java.lang.ProcessBuilder(..)}）；</li>
 *   <li>宿主 bean 的反射属性/方法访问；</li>
 *   <li>危险成员与接收者（{@code class} / {@code getClass} / {@code ClassLoader} / {@code Runtime} 等）。</li>
 * </ul>
 * 仅保留字符串/集合/Map 常用方法与只读数据访问，满足脚本做数据变换的正常需求，同时堵住表达式注入 RCE。
 */
public class ZLangSandbox {

    public Object eval(String sourceCode, Map<String, Object> params) {
        try {
            return new ZEvaluator(false).eval(sourceCode, params);
        } catch (ZLangException e) {
            String blocked = sandboxReason(e);
            if (blocked != null) {
                throw new ScriptSecurityException("ZLang 表达式被沙箱拦截: " + blocked, e);
            }
            throw new RuntimeException(e.getMessage(), e);
        }
    }

    /** 沿 cause 链找沙箱拦截原因；ZEvaluator 会在外层包 "Failed to evaluate expression" 前缀 */
    private static String sandboxReason(Throwable t) {
        for (Throwable cur = t; cur != null; cur = cur.getCause() == cur ? null : cur.getCause()) {
            String msg = cur.getMessage();
            if (msg != null && (msg.contains("ZLang sandbox") || msg.contains("not allowed")
                    || msg.contains("Host bean") || msg.contains("未定义函数")
                    || msg.contains("语法错误") || msg.contains("not allowed in ZLang"))) {
                return msg;
            }
        }
        return null;
    }
}
