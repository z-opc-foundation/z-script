package com.zifang.z.script.core.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zifang.z.meta.api.annotation.BizField;
import com.zifang.z.meta.api.annotation.BizModel;

import java.util.Date;

/**
 * z-script 工程工作台实体。
 * <p>
 * 对应表: z_script_project。一个工程 = 多文件 ZLang 脚本集合（files_json 为 路径→源码 的 JSON 对象），
 * 加上入口声明 entrySpec（{@code path} 或 {@code path#function}），
 * 供控制台的 IDEA 风格工程工作台按工程维度编辑与运行。
 */
@BizModel(name = "z-script 工程工作台实体", module = "z-script", description = "z-script 工程工作台实体，对应表 z_script_project：多文件 ZLang 工程与入口声明")
@TableName("z_script_project")
public class ScriptProjectDO {

    @TableId(type = IdType.AUTO)
    @BizField(name = "主键 ID", type = BizField.FieldType.INTEGER)
    private Long id;

    @BizField(name = "工程编码 (唯一)", type = BizField.FieldType.STRING)
    private String projectCode;

    @BizField(name = "工程名称", type = BizField.FieldType.STRING)
    private String projectName;

    @BizField(name = "工程描述", type = BizField.FieldType.STRING)
    private String description;

    @BizField(name = "入口声明 (path 或 path#function)", type = BizField.FieldType.STRING)
    private String entrySpec;

    @BizField(name = "工程文件集合 (JSON: 路径→源码)", type = BizField.FieldType.STRING)
    private String filesJson;

    @BizField(name = "创建人 ID", type = BizField.FieldType.STRING)
    private String creatorId;

    @BizField(name = "租户编码", type = BizField.FieldType.STRING)
    private String tenantCode;

    @TableLogic
    @BizField(name = "逻辑删除: 0=正常, 1=已删", type = BizField.FieldType.INTEGER)
    private Integer deleted;

    @BizField(name = "创建时间", type = BizField.FieldType.DATETIME)
    private Date createTime;

    @BizField(name = "更新时间", type = BizField.FieldType.DATETIME)
    private Date updateTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getProjectCode() {
        return projectCode;
    }

    public void setProjectCode(String projectCode) {
        this.projectCode = projectCode;
    }

    public String getProjectName() {
        return projectName;
    }

    public void setProjectName(String projectName) {
        this.projectName = projectName;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getEntrySpec() {
        return entrySpec;
    }

    public void setEntrySpec(String entrySpec) {
        this.entrySpec = entrySpec;
    }

    public String getFilesJson() {
        return filesJson;
    }

    public void setFilesJson(String filesJson) {
        this.filesJson = filesJson;
    }

    public String getCreatorId() {
        return creatorId;
    }

    public void setCreatorId(String creatorId) {
        this.creatorId = creatorId;
    }

    public String getTenantCode() {
        return tenantCode;
    }

    public void setTenantCode(String tenantCode) {
        this.tenantCode = tenantCode;
    }

    public Integer getDeleted() {
        return deleted;
    }

    public void setDeleted(Integer deleted) {
        this.deleted = deleted;
    }

    public Date getCreateTime() {
        return createTime;
    }

    public void setCreateTime(Date createTime) {
        this.createTime = createTime;
    }

    public Date getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(Date updateTime) {
        this.updateTime = updateTime;
    }
}
