package com.zifang.z.script.web.dto;

import com.zifang.z.meta.api.annotation.BizField;
import com.zifang.z.meta.api.annotation.BizModel;


import java.util.Date;

/**
 * 创建 API Key 响应 DTO.
 * <p>
 * 包含新建的 apiKey、仅返回一次的明文 secret 及元信息.
 */
@BizModel(name = "创建 API Key 响应", module = "z-script", description = "创建 API Key 响应")
public class ApiKeyCreateResponse {

    @BizField(name = "API Key 标识", type = BizField.FieldType.STRING)
    private String apiKey;

    @BizField(name = "明文 Secret（仅返回 1 次，需立即保存）", type = BizField.FieldType.STRING)
    private String plainSecret;

    @BizField(name = "应用名称", type = BizField.FieldType.STRING)
    private String appName;

    @BizField(name = "权限范围", type = BizField.FieldType.STRING)
    private String scope;

    @BizField(name = "状态", type = BizField.FieldType.INTEGER)
    private Integer status;

    @BizField(name = "创建时间", type = BizField.FieldType.DATETIME)
    private Date createTime;

    @BizField(name = "Secret 保存提示", type = BizField.FieldType.STRING)
    private String secretHint;

    public ApiKeyCreateResponse() {
    }

    public ApiKeyCreateResponse(String apiKey, String plainSecret, String appName,
                                Integer status, String scope, Date createTime) {
        this.apiKey = apiKey;
        this.plainSecret = plainSecret;
        this.appName = appName;
        this.status = status;
        this.scope = scope;
        this.createTime = createTime;
        this.secretHint = "⚠️ 明文 Secret 仅返回 1 次, 请立即保存到安全位置 (推荐 Bitwarden / 1Password / Vault)";
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getPlainSecret() {
        return plainSecret;
    }

    public void setPlainSecret(String plainSecret) {
        this.plainSecret = plainSecret;
    }

    public String getAppName() {
        return appName;
    }

    public void setAppName(String appName) {
        this.appName = appName;
    }

    public String getScope() {
        return scope;
    }

    public void setScope(String scope) {
        this.scope = scope;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public Date getCreateTime() {
        return createTime;
    }

    public void setCreateTime(Date createTime) {
        this.createTime = createTime;
    }

    public String getSecretHint() {
        return secretHint;
    }

    public void setSecretHint(String secretHint) {
        this.secretHint = secretHint;
    }
}
