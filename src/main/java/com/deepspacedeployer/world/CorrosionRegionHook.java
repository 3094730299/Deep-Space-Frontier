package com.deepspacedeployer.world;

import com.deepspacedeployer.DeepSpaceDeployer;
import net.neoforged.fml.ModList;

/**
 * 群系注入的"安全开关"。
 *
 * <p>没装 TerraBlender 时<b>完全不碰</b> TerraBlender 的类（连验证都不碰）：
 * 真正用到 TerraBlender 的代码在 {@link CorrosionRegionBootstrap} 里，
 * 只有确认装了才会去调用它。</p>
 */
public final class CorrosionRegionHook {

    public static void register() {
        if (!ModList.get().isLoaded("terrablender")) {
            DeepSpaceDeployer.LOGGER.info("[深空铸造体][群系] 没装 TerraBlender，跳过腐蚀荒原的群系注入");
            return;
        }
        CorrosionRegionBootstrap.init();
    }

    private CorrosionRegionHook() {
    }
}
