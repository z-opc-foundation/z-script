package com.zifang.z.script.web.host;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

/**
 * 宿主侧胶水装配 (2026-10-03 自 z-opc main-starter 平移):
 * ScriptRunAliasController (/api/script-run/list 前端别名面).
 *
 * <p>跟随 z.script.host.enabled 开关 (默认关): 寄生 all-in-one 模式由宿主打开.
 */
@Configuration
@ConditionalOnProperty(prefix = "z.script.host", name = "enabled", havingValue = "true", matchIfMissing = false)
@ComponentScan(basePackages = "com.zifang.z.script.web.host")
public class ScriptHostAutoConfiguration {

    /**
     * 板块资产自上报声明 (4A 资产台账)。实际是否上报听宿主 z.ctc.asset.enabled
     * (z-ctc-asset-starter 装配层闸门), 本 bean 只挂声明, 缺 starter 依赖时也不受影响。
     */
    @org.springframework.context.annotation.Bean("zscript_asset_manifest_provider")
    public ScriptAssetManifestProvider zscriptAssetManifestProvider() {
        return new ScriptAssetManifestProvider();
    }
}