package com.deepspacedeployer.world;

import com.deepspacedeployer.DeepSpaceDeployer;
import terrablender.api.Regions;

/**
 * <b>只有在确认装了 TerraBlender 之后</b>才会被加载的类。
 *
 * <p>为什么单独拆一个类：JVM 在验证方法字节码时会解析里面引用到的类型。
 * 如果把 {@code new CorrosionRegion()} 直接写在 {@link CorrosionRegionHook#register()}
 * 里，即使前面有 {@code ModList.isLoaded} 判断，验证阶段仍可能去加载
 * {@code terrablender.api.Region} → 没装就 {@code NoClassDefFoundError} 崩在模组构造期。
 *
 * <p>拆出来以后：{@code register()} 的方法体只引用本类（加载本类不涉及 TerraBlender），
 * 本类被<b>调用</b>时才验证/解析 TerraBlender 类型 —— 那时已经确认它存在了。</p>
 */
public final class CorrosionRegionBootstrap {

    /** 真正注册。调用方必须先确认 TerraBlender 存在。 */
    static void init() {
        try {
            Regions.register(new CorrosionRegion());
            DeepSpaceDeployer.LOGGER.info("[深空铸造体][群系] 已注册腐蚀荒原（热+干 主世界区域，权重 4）");
        } catch (Throwable t) {
            DeepSpaceDeployer.LOGGER.warn("[深空铸造体][群系] 腐蚀荒原注册失败（不影响其它功能）：{}", t.toString());
        }
    }

    private CorrosionRegionBootstrap() {
    }
}
