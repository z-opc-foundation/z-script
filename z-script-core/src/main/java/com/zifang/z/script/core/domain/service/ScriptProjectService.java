package com.zifang.z.script.core.domain.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.zifang.z.script.core.domain.entity.ScriptProjectDO;

import java.util.List;

public interface ScriptProjectService extends IService<ScriptProjectDO> {

    ScriptProjectDO getByProjectCode(String projectCode);

    List<ScriptProjectDO> listProjects();

    boolean saveProject(ScriptProjectDO project);

    boolean updateProject(ScriptProjectDO project);

    boolean deleteByProjectCode(String projectCode);
}
