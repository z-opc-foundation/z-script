package com.zifang.z.script.core.domain.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zifang.z.meta.api.annotation.BizMethod;
import com.zifang.z.script.core.domain.entity.ScriptProjectDO;
import com.zifang.z.script.core.domain.mapper.ScriptProjectMapper;
import com.zifang.z.script.core.domain.service.ScriptProjectService;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ScriptProjectServiceImpl extends ServiceImpl<ScriptProjectMapper, ScriptProjectDO>
        implements ScriptProjectService {

    @Override
    @BizMethod(name = "getByProjectCode", module = "z-script", description = "", operation = BizMethod.Operation.QUERY)
    public ScriptProjectDO getByProjectCode(String projectCode) {
        if (projectCode == null || projectCode.trim().isEmpty()) {
            return null;
        }
        return getOne(new LambdaQueryWrapper<ScriptProjectDO>()
                .eq(ScriptProjectDO::getProjectCode, projectCode.trim())
                .last("LIMIT 1"));
    }

    @Override
    @BizMethod(name = "listProjects", module = "z-script", description = "", operation = BizMethod.Operation.QUERY)
    public List<ScriptProjectDO> listProjects() {
        return list(new LambdaQueryWrapper<ScriptProjectDO>()
                .orderByDesc(ScriptProjectDO::getUpdateTime)
                .orderByDesc(ScriptProjectDO::getId));
    }

    @Override
    @BizMethod(name = "saveProject", module = "z-script", description = "", operation = BizMethod.Operation.CREATE)
    public boolean saveProject(ScriptProjectDO project) {
        return save(project);
    }

    @Override
    @BizMethod(name = "updateProject", module = "z-script", description = "", operation = BizMethod.Operation.UPDATE)
    public boolean updateProject(ScriptProjectDO project) {
        return updateById(project);
    }

    @Override
    @BizMethod(name = "deleteByProjectCode", module = "z-script", description = "", operation = BizMethod.Operation.DELETE)
    public boolean deleteByProjectCode(String projectCode) {
        ScriptProjectDO project = getByProjectCode(projectCode);
        if (project == null) {
            return false;
        }
        return removeById(project.getId());
    }
}
