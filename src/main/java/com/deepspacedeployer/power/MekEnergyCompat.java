package com.deepspacedeployer.power;

import com.deepspacedeployer.registry.ModBlockEntities;
import mekanism.api.Action;
import mekanism.api.energy.IStrictEnergyHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * Mekanism 电缆兼容（<b>只有装了 Mekanism 才会加载这个类</b>）。
 *
 * <p>Mekanism 的通用电缆走的是它自己的 {@code IStrictEnergyHandler}，光注册 NeoForge 的
 * {@code IEnergyStorage} 只够"直接贴着放电池"，电缆不会接上来。这里把同一份能量字段
 * 再按 Mekanism 的接口暴露一遍，1 FE 按 1 J 处理（本模组只做蓄能，不做单位换算）。</p>
 *
 * <p>一次注册两台机器（发动机 / 蓄电池）；以后再加储能方块，只要实现
 * {@link EnergyBlockAccess} 并在这里补两行。</p>
 */
public final class MekEnergyCompat {

    private MekEnergyCompat() {
    }

    public static void register(RegisterCapabilitiesEvent event) {
        registerAll(event, ModBlockEntities.ELECTRIC_ENGINE.get());
        registerAll(event, ModBlockEntities.BASIC_BATTERY.get());
        registerAll(event, ModBlockEntities.GENERATOR.get());
    }

    /**
     * 主动输出用：把电推进相邻的 Mek 机器。
     *
     * <p>Mek 的机器 / 能量立方只认自己那张 FE 表（{@code Capabilities.ENERGY}），
     * 用 NeoForge 的 {@code Capabilities.EnergyStorage} 查是查不到的，所以要单独试一次。</p>
     */
    public static int pushInto(Level level, BlockPos pos, Direction side, int amount) {
        if (amount <= 0) {
            return 0;
        }
        IEnergyStorage sink = level.getCapability(
                mekanism.common.capabilities.Capabilities.ENERGY.block(), pos, side);
        if (sink == null || !sink.canReceive()) {
            return 0;
        }
        return sink.receiveEnergy(amount, false);
    }

    /** 主动取电用：从相邻的 Mek 机器里抽电。 */
    public static int pullFrom(Level level, BlockPos pos, Direction side, int amount) {
        if (amount <= 0) {
            return 0;
        }
        IEnergyStorage source = level.getCapability(
                mekanism.common.capabilities.Capabilities.ENERGY.block(), pos, side);
        if (source == null || !source.canExtract()) {
            return 0;
        }
        return source.extractEnergy(amount, false);
    }

    /**
     * 两张表都要注册：{@code STRICT_ENERGY} 给通用电缆，{@code ENERGY} 给能量立方 / 线缆的
     * FE 侧。它们是能力系统里两张独立的查询表，漏一张就会"贴着能充、接线不通"。
     */
    private static <T extends net.minecraft.world.level.block.entity.BlockEntity & EnergyBlockAccess>
    void registerAll(RegisterCapabilitiesEvent event, net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        // ① Mekanism 的"严格能量"接口（通用电缆走这个）
        event.registerBlockEntity(mekanism.common.capabilities.Capabilities.STRICT_ENERGY.block(), type,
                (blockEntity, side) -> blockEntity.exposesEnergyTo(side) ? new Handler(blockEntity) : null);

        // ② Mekanism 自己的 FE 接口（能量立方 / 线缆的 FE 侧走这个）
        event.registerBlockEntity(mekanism.common.capabilities.Capabilities.ENERGY.block(), type,
                (blockEntity, side) -> blockEntity.exposesEnergyTo(side) ? blockEntity : null);
    }

    private record Handler(EnergyBlockAccess block) implements IStrictEnergyHandler {

        @Override
        public int getEnergyContainerCount() {
            return 1;
        }

        @Override
        public long getEnergy(int container) {
            return block.getEnergyStored();
        }

        @Override
        public void setEnergy(int container, long energy) {
            block.setEnergyDirect(energy);
        }

        @Override
        public long getMaxEnergy(int container) {
            return block.getMaxEnergyStored();
        }

        @Override
        public long getNeededEnergy(int container) {
            return Math.max(0L, (long) block.getMaxEnergyStored() - block.getEnergyStored());
        }

        @Override
        public long insertEnergy(int container, long amount, Action action) {
            if (amount <= 0) {
                return 0L;
            }
            return block.receiveEnergy((int) Math.min(amount, Integer.MAX_VALUE), action.simulate());
        }

        /** 能不能放电由方块自己决定：发动机的 {@code extractEnergy} 恒返回 0，蓄电池真放。 */
        @Override
        public long extractEnergy(int container, long amount, Action action) {
            if (amount <= 0) {
                return 0L;
            }
            return block.extractEnergy((int) Math.min(amount, Integer.MAX_VALUE), action.simulate());
        }
    }
}
