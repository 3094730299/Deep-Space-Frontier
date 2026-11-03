package com.deepspacedeployer.nuclear;

import com.deepspacedeployer.registry.ModBlockEntities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/**
 * Mekanism 热量的注册（<b>只有装了 Mekanism 时才会加载这个类</b>）。
 *
 * <p>把 Mekanism 类型全部关在这里，别让方块实体/能力注册表的签名碰到它们，
 * 否则没装 Mek 的客户端会在类校验阶段直接 NoClassDefFoundError。</p>
 */
public final class NuclearHeatCompat {

    private NuclearHeatCompat() {
    }

    public static void register(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(mekanism.common.capabilities.Capabilities.HEAT,
                ModBlockEntities.NUCLEAR_FUEL_STORAGE.get(),
                (blockEntity, side) -> (mekanism.api.heat.IHeatHandler) blockEntity.heatHandler());
    }
}
