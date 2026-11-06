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
        // 基础电力发动机：六面都能接 FE（CC&A 电线 / 漏斗式供电都走这张表）
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.ELECTRIC_ENGINE.get(),
                (blockEntity, side) -> blockEntity.exposesEnergyTo(side) ? blockEntity : null);
        // 基础蓄电池：六面都能充能、都能放电
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.BASIC_BATTERY.get(),
                (blockEntity, side) -> blockEntity.exposesEnergyTo(side) ? blockEntity : null);
        // 基础发电机：只有相对 FACING 的左、右两面出电（背面接传动轴）
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.GENERATOR.get(),
                (blockEntity, side) -> blockEntity.exposesEnergyTo(side) ? blockEntity : null);
        // 核燃料棒存储仓：Mekanism 热量（六面都提供，按相邻面传热）
        // 发动机 + 蓄电池：Mekanism 电缆（STRICT_ENERGY / ENERGY 两张表一起注册）
        if (net.neoforged.fml.ModList.get().isLoaded("mekanism")) {
            com.deepspacedeployer.power.MekEnergyCompat.register(event);
        }
        DeepSpaceDeployer.LOGGER.debug("[深空铸造体] 物品能力已注册");
    }

    private ModCapabilities() {
    }
}
