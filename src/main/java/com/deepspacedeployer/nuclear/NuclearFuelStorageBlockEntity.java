package com.deepspacedeployer.nuclear;

import com.deepspacedeployer.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * 核燃料棒存储仓方块实体（M1 骨架）。
 *
 * <p>数值照《核燃料棒存储仓-实施文档》：6 个燃料槽、缓存 1152 亿 FE（long）。
 * M2 接 FE 能力、M3 双进度条、M4 发电结算、M5 热量、M6 传动杆、M7 UI。</p>
 */
public class NuclearFuelStorageBlockEntity extends KineticBlockEntity
        implements net.minecraft.world.inventory.ContainerData,
                   net.minecraft.world.MenuProvider {

    public static final int SLOT_COUNT = 6;
    public static final long ENERGY_CAPACITY = 115_200_000_000L;
    public static final long FE_PER_ROD_PER_TICK = 100_000L;
    public static final long ROD_TOTAL_FE = 57_600_000_000L;
    public static final int ROD_LIFETIME_TICKS = 576_000;
    public static final int MAX_WORK_RPM = 256;
    public static final int IDLE_FE_PER_TICK = 500;
    /** 熔岩级热量（文档 §九-3：待游戏内标定，先取 1000K） */
    public static final double HEAT_KELVIN = 1000.0D;
    /** 不发电时的环境温度 */
    public static final double AMBIENT_KELVIN = 300.0D;

    /** 当前温度：正在发电才是熔岩级 */
    public double currentTemperature() {
        return shouldGenerate() ? HEAT_KELVIN : AMBIENT_KELVIN;
    }

    /** 给能力注册用：任意面都给同一个热量接口（相邻面传热由 Mek 自己判断） */
    public mekanism.api.heat.IHeatHandler heatHandler() {
        return new NuclearHeatHandler(this::currentTemperature, AMBIENT_KELVIN);
    }

    private long energy;
    /** 界面开关：关掉就不发电 */
    private boolean enabled = true;

    /** 6 个燃料槽（只收核燃料棒） */
    private final ItemStackHandler rods = new ItemStackHandler(SLOT_COUNT) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stack.is(com.deepspacedeployer.registry.ModItems.FUEL_ROD.get());
        }

        @Override
        protected void onContentsChanged(int slot) {
            NuclearFuelStorageBlockEntity.this.setChanged();
        }
    };

    public NuclearFuelStorageBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.NUCLEAR_FUEL_STORAGE.get(), pos, state);
    }

    public boolean enabled() {
        return this.enabled;
    }

    public void toggleEnabled() {
        this.enabled = !this.enabled;
        setChanged();
    }

    public ItemStackHandler rods() {
        return this.rods;
    }

    /** 当前是否应该发电：传动杆在转 + 付得起维持耗电 + 缓存没满 */
    public boolean shouldGenerate() {
        return this.enabled
                && Math.abs(this.getSpeed()) > 0.01F
                && this.energy >= IDLE_FE_PER_TICK
                && this.energy < ENERGY_CAPACITY;
    }

    /** 应力：240 SU × 当前转速（Create 用 stressImpact 表现，这里返回 240） */
    @Override
    public float calculateStressApplied() {
        return 240.0F;
    }

    /** 每 tick：先让 Create 处理动力学，再做发电结算 */
    @Override
    public void tick() {
        super.tick();
        serverTick();
    }

    /**
     * 每 tick 结算：发电的棒扣总发电量，不发电的棒扣寿命；任一归零 → 变成棒壳。
     */
    public void serverTick() {
        if (this.level == null || this.level.isClientSide) {
            return;
        }
        boolean generating = shouldGenerate();
        if (generating) {
            this.energy -= IDLE_FE_PER_TICK;      // 开启状态维持耗电
        }
        long produced = 0L;
        boolean changed = false;
        for (int i = 0; i < this.rods.getSlots(); i++) {
            ItemStack stack = this.rods.getStackInSlot(i);
            if (stack.isEmpty()
                    || !stack.is(com.deepspacedeployer.registry.ModItems.FUEL_ROD.get())) {
                continue;
            }
            long total = stack.getOrDefault(NuclearComponents.FUEL_TOTAL.get(), ROD_TOTAL_FE);
            int life = stack.getOrDefault(NuclearComponents.FUEL_LIFE.get(), ROD_LIFETIME_TICKS);
            long room = ENERGY_CAPACITY - this.energy - produced;
            if (generating && room > 0) {
                long gain = Math.min(FE_PER_ROD_PER_TICK, room);
                total -= gain;
                produced += gain;
            } else {
                life--;
            }
            if (total <= 0L || life <= 0) {
                this.rods.setStackInSlot(i,
                        new ItemStack(com.deepspacedeployer.registry.ModItems.FUEL_ROD_SHELL.get()));
            } else {
                stack.set(NuclearComponents.FUEL_TOTAL.get(), total);
                stack.set(NuclearComponents.FUEL_LIFE.get(), life);
            }
            changed = true;
        }
        if (produced > 0) {
            this.energy = Math.min(ENERGY_CAPACITY, this.energy + produced);
            changed = true;
        }
        if (changed) {
            setChanged();
        }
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

    // ---------------- 界面数据（6 个 int 槽） ----------------

    @Override
    public int getCount() {
        return 6;
    }

    @Override
    public int get(int index) {
        return switch (index) {
            case 0 -> (int) (this.energy & 0xFFFFFFFFL);
            case 1 -> (int) (this.energy >>> 32);
            case 2 -> this.enabled ? 1 : 0;
            case 3 -> activeRods();
            case 4 -> (int) (Math.abs(this.getSpeed()) * 100.0F);
            case 5 -> shouldGenerate() ? 1 : 0;
            default -> 0;
        };
    }

    @Override
    public void set(int index, int value) {
        // 服务端权威，客户端只读
    }

    public int activeRods() {
        int count = 0;
        for (int i = 0; i < this.rods.getSlots(); i++) {
            if (!this.rods.getStackInSlot(i).isEmpty()) {
                count++;
            }
        }
        return count;
    }

    // ---------------- 菜单 ----------------

    @Override
    public net.minecraft.network.chat.Component getDisplayName() {
        return net.minecraft.network.chat.Component.translatable("block.deepspacedeployer.nuclear_fuel_storage");
    }

    @Override
    public net.minecraft.world.inventory.AbstractContainerMenu createMenu(
            int id, net.minecraft.world.entity.player.Inventory inventory,
            net.minecraft.world.entity.player.Player player) {
        return new NuclearFuelStorageMenu(id, inventory, this);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putLong("Energy", this.energy);
        tag.putBoolean("Enabled", this.enabled);
        tag.put("Rods", this.rods.serializeNBT(registries));
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        this.energy = tag.getLong("Energy");
        this.enabled = !tag.contains("Enabled") || tag.getBoolean("Enabled");
        if (tag.contains("Rods")) {
            this.rods.deserializeNBT(registries, tag.getCompound("Rods"));
        }
    }
}
