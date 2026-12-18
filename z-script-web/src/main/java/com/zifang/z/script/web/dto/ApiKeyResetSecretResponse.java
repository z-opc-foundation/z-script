package com.zifang.z.script.web.dto;

import com.zifang.z.meta.api.annotation.BizField;
import com.zifang.z.meta.api.annotation.BizModel;


/**
 * 重置 Secret 响应 DTO.
 * <p>
 * 包含重置后的明文 secret 及提示信息.
 */
@BizModel(name = "重置 API Key Secret 响应", module = "z-script", description = "重置 API Key Secret 响应")
public class ApiKeyResetSecretResponse {

    @BizField(name = "API Key ID", type = BizField.FieldType.INTEGER)
    private Long id;

    @BizField(name = "新明文 Secret（旧 Secret 立即失效）", type = BizField.FieldType.STRING)
    private String plainSecret;

    @BizField(name = "Secret 重置提示", type = BizField.FieldType.STRING)
    private String secretHint;

    public ApiKeyResetSecretResponse() {
    }

    public ApiKeyResetSecretResponse(Long id, String plainSecret) {
        this.id = id;
        this.plainSecret = plainSecret;
        this.secretHint = "⚠️ 新 Secret 已生效, 旧 Secret 立即失效";
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getPlainSecret() {
        return plainSecret;
    }

    public void setPlainSecret(String plainSecret) {
        this.plainSecret = plainSecret;
    }

    public String getSecretHint() {
        return secretHint;
    }

    public void setSecretHint(String secretHint) {
        this.secretHint = secretHint;
    }
}
