package com.zifang.z.script.engine.sandbox;

import com.zifang.util.zlang.ZLangSecurityException;
import com.zifang.util.zlang.ZLangTimeoutException;

import java.util.Map;

/**
 * ZLang 表达式沙箱（z-script 侧兼容包装）：执行委托给 z-util-expr-zlang 的公共
 * {@link com.zifang.util.zlang.ZLangSandbox}（表达式模式 hostAccess=false），
 * 本类只负责把公共异常映射为 z-script 的 {@link ScriptSecurityException}/{@link ScriptTimeoutException}。
 */
public class ZLangSandbox {

    private final com.zifang.util.zlang.ZLangSandbox delegate = new com.zifang.util.zlang.ZLangSandbox();

    public Object eval(String sourceCode, Map<String, Object> params) {
        try {
            return delegate.eval(sourceCode, params);
        } catch (ZLangSecurityException e) {
            throw new ScriptSecurityException(e.getMessage(), e);
        } catch (ZLangTimeoutException e) {
            throw new ScriptTimeoutException(e.getMessage(), e);
        }
    }
}
