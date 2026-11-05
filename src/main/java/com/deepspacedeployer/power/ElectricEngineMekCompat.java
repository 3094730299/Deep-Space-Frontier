package com.deepspacedeployer.power;

import com.deepspacedeployer.registry.ModBlockEntities;
import mekanism.api.Action;
import mekanism.api.energy.IStrictEnergyHandler;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/**
 * Mekanism 电缆兼容（<b>只有装了 Mekanism 才会加载这个类</b>）。
 *
 * <p>Mekanism 的通用电缆走的是它自己的 {@code IStrictEnergyHandler}，光注册 NeoForge 的
 * {@code IEnergyStorage} 只够"直接贴着放电池"，电缆不会接上来。这里把同一个能量字段
 * 再按 Mekanism 的接口暴露一遍，1 FE 按 1 J 处理（本机只做蓄能，不做单位换算）。</p>
 */
public final class ElectricEngineMekCompat {

    private ElectricEngineMekCompat() {
    }

    public static void register(RegisterCapabilitiesEvent event) {
        // ① Mekanism 的"严格能量"接口（通用电缆走这个）
        event.registerBlockEntity(mekanism.common.capabilities.Capabilities.STRICT_ENERGY.block(),
                ModBlockEntities.ELECTRIC_ENGINE.get(),
                (blockEntity, side) -> blockEntity.isEnergySide(side) ? new Handler(blockEntity) : null);

        // ② Mekanism 自己的 FE 接口（能量立方 / 线缆的 FE 侧走这个，和 NeoForge 的
        //    Capabilities.EnergyStorage.BLOCK 是两个不同的查询表，必须都注册）
        event.registerBlockEntity(mekanism.common.capabilities.Capabilities.ENERGY.block(),
                ModBlockEntities.ELECTRIC_ENGINE.get(),
                (blockEntity, side) -> blockEntity.isEnergySide(side) ? blockEntity : null);
    }

    private record Handler(ElectricEngineBlockEntity engine) implements IStrictEnergyHandler {

        @Override
        public int getEnergyContainerCount() {
            return 1;
        }

        @Override
        public long getEnergy(int container) {
            return engine.energy();
        }

        @Override
        public void setEnergy(int container, long energy) {
            engine.setEnergyDirect(energy);
        }

        @Override
        public long getMaxEnergy(int container) {
            return ElectricEngineBlockEntity.ENERGY_CAPACITY;
        }

        @Override
        public long getNeededEnergy(int container) {
            return Math.max(0L, ElectricEngineBlockEntity.ENERGY_CAPACITY - engine.energy());
        }

        @Override
        public long insertEnergy(int container, long amount, Action action) {
            if (amount <= 0) {
                return 0L;
            }
            int accepted = engine.receiveEnergy((int) Math.min(amount, Integer.MAX_VALUE), action.simulate());
            return accepted;
        }

        @Override
        public long extractEnergy(int container, long amount, Action action) {
            return 0L;   // 只进不出（和 FE 那边一致）
        }
    }
}
