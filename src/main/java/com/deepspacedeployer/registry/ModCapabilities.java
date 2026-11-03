package com.deepspacedeployer.registry;

import com.deepspacedeployer.DeepSpaceDeployer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/**
 * 把方块实体接到 NeoForge 的能力系统上，机械手 / 漏斗 / 管道才能往收购站里塞物品。
 */
public final class ModCapabilities {

    @SubscribeEvent
    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.MACHINE.get(),
                (blockEntity, side) -> blockEntity.itemHandler());
        // 小型油仓：六面都能接管道 / 泵 / 桶
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, ModBlockEntities.OIL_TANK.get(),
                (blockEntity, side) -> blockEntity);
        // 基础电力发动机：只从"正面左边"那一面接 FE
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.ELECTRIC_ENGINE.get(),
                (blockEntity, side) -> blockEntity.energyStorage(side));
        // 核燃料棒存储仓：FE 电力（正面不导出，其余五面可接）
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.NUCLEAR_FUEL_STORAGE.get(),
                (blockEntity, side) -> blockEntity.energyStorage(side));
        // 核燃料棒存储仓的 6 个燃料槽（漏斗/机械手可进出）
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.NUCLEAR_FUEL_STORAGE.get(),
                (blockEntity, side) -> blockEntity.rods());
        // 核燃料棒存储仓：Mekanism 热量（六面都提供，按相邻面传热）
        if (net.neoforged.fml.ModList.get().isLoaded("mekanism")) {
            event.registerBlockEntity(mekanism.common.capabilities.Capabilities.HEAT,
                    ModBlockEntities.NUCLEAR_FUEL_STORAGE.get(),
                    (blockEntity, side) -> blockEntity.heatHandler());
        }
        DeepSpaceDeployer.LOGGER.debug("[深空铸造体] 物品能力已注册");
    }

    private ModCapabilities() {
    }
}
