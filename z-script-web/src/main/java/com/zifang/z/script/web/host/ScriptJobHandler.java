package com.zifang.z.script.web.host;

import com.zifang.z.schedule.core.model.ReturnT;
import com.zifang.z.script.core.domain.entity.Script;
import com.zifang.z.script.core.domain.service.ScriptService;
import com.zifang.z.script.engine.ExecutionResult;
import com.zifang.z.script.engine.ScriptEngine;
import org.springframework.stereotype.Component;

import jakarta.annotation.Resource;

/**
 * z-schedule 的脚本执行器：{@code executorParam} 填脚本中心的 {@code scriptCode}。
 *
 * <p>bean 名 {@code scriptJobHandler} 就是 {@code z_schedule_job_info.executor_handler} 要写的值。
 * z-schedule 的派发是 {@code applicationContext.getBean(handler)} 后反射调
 * {@code execute(String)} / {@code execute(TriggerParam)}，所以这里只需暴露 {@code execute(String)}。</p>
 *
 * <p>返回值走 {@link ReturnT}：handler 自己说失败，调度日志才不会被回写成成功。</p>
 */
@Component("scriptJobHandler")
public class ScriptJobHandler {

    @Resource
    private ScriptService scriptService;

    @Resource
    private ScriptEngine scriptEngine;

    public ReturnT<String> execute(String param) {
        if (param == null || param.trim().isEmpty()) {
            return ReturnT.fail("executorParam 必须是脚本编码");
        }
        String scriptCode = param.trim();
        Script script = scriptService.getByScriptCode(scriptCode);
        if (script == null) {
            return ReturnT.fail("脚本不存在: " + scriptCode);
        }
        ExecutionResult result = scriptEngine.execute(script, null);
        return result.isSuccess()
                ? ReturnT.success("ok, " + result.getDurationMs() + "ms")
                : ReturnT.fail(result.getErrorMessage());
    }
}
