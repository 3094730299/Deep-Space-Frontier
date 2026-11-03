package com.deepspacedeployer.nuclear;

import com.deepspacedeployer.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * 核燃料棒存储仓方块实体（M1 骨架）。
 *
 * <p>数值照《核燃料棒存储仓-实施文档》：6 个燃料槽、缓存 1152 亿 FE（long）。
 * M2 接 FE 能力、M3 双进度条、M4 发电结算、M5 热量、M6 传动杆、M7 UI。</p>
 */
public class NuclearFuelStorageBlockEntity extends BlockEntity {

    public static final int SLOT_COUNT = 6;
    public static final long ENERGY_CAPACITY = 115_200_000_000L;
    public static final long FE_PER_ROD_PER_TICK = 100_000L;
    public static final long ROD_TOTAL_FE = 57_600_000_000L;
    public static final int ROD_LIFETIME_TICKS = 576_000;
    public static final int MAX_WORK_RPM = 256;
    public static final int IDLE_FE_PER_TICK = 500;

    private long energy;

    public NuclearFuelStorageBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.NUCLEAR_FUEL_STORAGE.get(), pos, state);
    }

    public long energy() {
        return this.energy;
    }

    public void setEnergy(long value) {
        this.energy = Math.max(0L, Math.min(ENERGY_CAPACITY, value));
        setChanged();
    }

    /** 正面不可导出电力，其余五面都可以（文档 §2.1） */
    public boolean canAccessEnergySide(@org.jetbrains.annotations.Nullable Direction side) {
        if (side == null) {
            return true;
        }
        try {
            Direction facing = this.getBlockState()
                    .getValue(com.deepspacedeployer.nuclear.NuclearFuelStorageBlock.FACING);
            return side != facing;
        } catch (Throwable ignored) {
            return true;
        }
    }

    /**
     * 对外的 FE 视图。
     *
     * <p>内部缓存是 {@code long}（1152 亿），而 {@code IEnergyStorage} 全是 {@code int}：
     * 所以这里对外按 {@link Integer#MAX_VALUE} 分片，外部一轮取不完就下一 tick 继续。</p>
     */
    public IEnergyStorage energyStorage(Direction side) {
        if (!canAccessEnergySide(side)) {
            return null;
        }
        return new IEnergyStorage() {
            @Override
            public int receiveEnergy(int toReceive, boolean simulate) {
                if (toReceive <= 0) {
                    return 0;
                }
                long room = ENERGY_CAPACITY - energy;
                int accepted = (int) Math.min(Math.min((long) toReceive, room), Integer.MAX_VALUE);
                if (accepted <= 0) {
                    return 0;
                }
                if (!simulate) {
                    energy += accepted;
                    setChanged();
                }
                return accepted;
            }

            @Override
            public int extractEnergy(int toExtract, boolean simulate) {
                if (toExtract <= 0) {
                    return 0;
                }
                int given = (int) Math.min(Math.min((long) toExtract, energy), Integer.MAX_VALUE);
                if (given <= 0) {
                    return 0;
                }
                if (!simulate) {
                    energy -= given;
                    setChanged();
                }
                return given;
            }

            @Override
            public int getEnergyStored() {
                return (int) Math.min(energy, Integer.MAX_VALUE);
            }

            @Override
            public int getMaxEnergyStored() {
                return Integer.MAX_VALUE;
            }

            @Override
            public boolean canExtract() {
                return true;
            }

            @Override
            public boolean canReceive() {
                return true;
            }
        };
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putLong("Energy", this.energy);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.energy = tag.getLong("Energy");
    }
}
