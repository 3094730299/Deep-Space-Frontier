package com.deepspacedeployer.power;

import com.deepspacedeployer.registry.ModBlockEntities;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;
import java.util.Locale;

/**
 * 基础蓄电池：一块纯粹的 FE 储能源（六面都能充、都能放）。
 *
 * <ul>
 *   <li>容量 {@link #ENERGY_CAPACITY} FE，进出各限 {@link #MAX_RECEIVE} / {@link #MAX_EXTRACT} FE/t</li>
 *   <li>Fe 与 Mek 的 J 按 1:1 互换（见 {@link MekEnergyCompat}）</li>
 *   <li>比较器输出按电量 0~15 级，不看护目镜也能估个大概</li>
 *   <li>护目镜（Create 的工程师护目镜）读取存量 / 容量 / 充放上限</li>
 * </ul>
 */
public class BasicBatteryBlockEntity extends BlockEntity
        implements EnergyBlockAccess, GeoAnimatable, IHaveGoggleInformation {

    /** 基础档容量：装满够 256 RPM 的发动机跑约 100 分钟（640 FE/t）。 */
    public static final int ENERGY_CAPACITY = 4_000_000;
    public static final int MAX_RECEIVE = 2000;
    public static final int MAX_EXTRACT = 2000;

    /** 客户端同步节流：最快每 N tick 推一次（电量靠 capability 每 tick 都在变）。 */
    private static final int SYNC_INTERVAL = 10;
    /** 电量变化超过容量的 1/200 就提前同步一次，免得护目镜读数一格一格跳。 */
    private static final int SYNC_THRESHOLD = ENERGY_CAPACITY / 200;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private int energy;
    /** 上一次成功推给客户端的电量 */
    private int syncedEnergy = -1;
    private long lastSyncTick = Long.MIN_VALUE;
    /** 上一次通知比较器的档位（0~15），变了才发邻居更新 */
    private int lastAnalog = -1;

    public BasicBatteryBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BASIC_BATTERY.get(), pos, state);
    }

    public int energy() {
        return this.energy;
    }

    /** 0~15，给比较器用。 */
    public int analogOutput() {
        long level = Math.round(15.0D * this.energy / ENERGY_CAPACITY);
        return (int) Math.max(0L, Math.min(15L, level));
    }

    public double fillFraction() {
        return Math.min(1.0D, Math.max(0.0D, (double) this.energy / ENERGY_CAPACITY));
    }

    // ---------------- 储能（FE） ----------------

    @Override
    public int receiveEnergy(int toReceive, boolean simulate) {
        if (toReceive <= 0) {
            return 0;
        }
        int accepted = Math.min(Math.min(toReceive, MAX_RECEIVE), ENERGY_CAPACITY - this.energy);
        if (accepted <= 0) {
            return 0;
        }
        if (!simulate) {
            this.energy += accepted;
            onEnergyChanged();
        }
        return accepted;
    }

    @Override
    public int extractEnergy(int toExtract, boolean simulate) {
        if (toExtract <= 0) {
            return 0;
        }
        int taken = Math.min(Math.min(toExtract, MAX_EXTRACT), this.energy);
        if (taken <= 0) {
            return 0;
        }
        if (!simulate) {
            this.energy -= taken;
            onEnergyChanged();
        }
        return taken;
    }

    @Override
    public int getEnergyStored() {
        return this.energy;
    }

    @Override
    public int getMaxEnergyStored() {
        return ENERGY_CAPACITY;
    }

    @Override
    public boolean canExtract() {
        return true;
    }

    @Override
    public boolean canReceive() {
        return true;
    }

    /** 蓄电池六面都通：电线 / 电缆从哪面接都行。 */
    @Override
    public boolean exposesEnergyTo(Direction side) {
        return true;
    }

    @Override
    public void setEnergyDirect(long value) {
        int next = (int) Math.max(0L, Math.min(ENERGY_CAPACITY, value));
        if (next == this.energy) {
            return;
        }
        this.energy = next;
        onEnergyChanged();
    }

    /**
     * 电量真的变了才会走到这里：标脏、按档位戳比较器、按节流推客户端。
     */
    private void onEnergyChanged() {
        setChanged();
        if (this.level == null || this.level.isClientSide) {
            return;
        }
        int analog = analogOutput();
        if (analog != this.lastAnalog) {
            this.lastAnalog = analog;
            this.level.updateNeighbourForOutputSignal(this.worldPosition, getBlockState().getBlock());
        }
        long now = this.level.getGameTime();
        boolean far = Math.abs(this.energy - this.syncedEnergy) >= SYNC_THRESHOLD;
        if (far || now - this.lastSyncTick >= SYNC_INTERVAL) {
            this.lastSyncTick = now;
            this.syncedEnergy = this.energy;
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(),
                    Block.UPDATE_CLIENTS);
        }
    }

    // ---------------- 主动输出（扳手右键切换） ----------------

    /** 主动输出模式：看方块状态上的 {@code output} 属性。 */
    public boolean isOutputMode() {
        BlockState state = getBlockState();
        return state.hasProperty(BasicBatteryBlock.OUTPUT) && state.getValue(BasicBatteryBlock.OUTPUT);
    }

    /** 方块 ticker 每 tick 调一次；只有服务端 + 主动模式 + 有电才真干活。 */
    public void tick() {
        if (this.level == null || this.level.isClientSide) {
            return;
        }
        if (this.energy <= 0 || !isOutputMode()) {
            return;
        }
        pushToNeighbours();
    }

    /**
     * 往六个邻居推电，总量不超过 {@link #MAX_EXTRACT}/tick。
     *
     * <p>先查 NeoForge 的 FE 表（CC&amp;A 机器、本模组的发动机都在这张表上），
     * 查不到再试 Mek 的表（Mek 的机器只认自己那张）。</p>
     */
    private void pushToNeighbours() {
        int budget = MAX_EXTRACT;
        int before = this.energy;
        for (Direction side : Direction.values()) {
            if (budget <= 0 || this.energy <= 0) {
                break;
            }
            BlockPos target = this.worldPosition.relative(side);
            if (!this.level.isLoaded(target)) {
                continue;
            }
            int sent = pushTo(target, side.getOpposite(), Math.min(budget, this.energy));
            if (sent > 0) {
                this.energy -= sent;
                budget -= sent;
            }
        }
        if (this.energy != before) {
            onEnergyChanged();
        }
    }

    private int pushTo(BlockPos target, Direction face, int amount) {
        if (amount <= 0) {
            return 0;
        }
        // 两块都开着主动输出的电池会互相来回弹，跳过对面那块
        if (this.level.getBlockEntity(target) instanceof BasicBatteryBlockEntity other
                && other.isOutputMode()) {
            return 0;
        }
        IEnergyStorage sink = this.level.getCapability(Capabilities.EnergyStorage.BLOCK, target, face);
        if (sink != null && sink.canReceive()) {
            int accepted = sink.receiveEnergy(amount, false);
            if (accepted > 0) {
                return accepted;
            }
        }
        if (ModList.get().isLoaded("mekanism")) {
            return MekEnergyCompat.pushInto(this.level, target, face, amount);
        }
        return 0;
    }

    // ---------------- 同步去客户端（护目镜读数要用） ----------------

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return this.saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("BatteryEnergy", this.energy);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.energy = Math.max(0, Math.min(ENERGY_CAPACITY,
                tag.contains("BatteryEnergy") ? tag.getInt("BatteryEnergy") : 0));
        this.syncedEnergy = this.energy;
    }

    // ---------------- 护目镜 ----------------

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.translatable("block.deepspacedeployer.basic_battery")
                .withStyle(ChatFormatting.WHITE));
        tooltip.add(Component.translatable("deepspacedeployer.goggles.battery_store",
                        format(this.energy), format(ENERGY_CAPACITY))
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("deepspacedeployer.goggles.battery_flow",
                        format(MAX_RECEIVE), format(MAX_EXTRACT))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("deepspacedeployer.goggles.battery_level",
                        String.format(Locale.ROOT, "%.0f", fillFraction() * 100.0D))
                .withStyle(levelStyle()));
        tooltip.add(Component.translatable(isOutputMode()
                        ? "deepspacedeployer.goggles.battery_out_on"
                        : "deepspacedeployer.goggles.battery_out_off")
                .withStyle(isOutputMode() ? ChatFormatting.GOLD : ChatFormatting.DARK_GRAY));
        return true;
    }

    private ChatFormatting levelStyle() {
        double fill = fillFraction();
        if (fill <= 0.0D) {
            return ChatFormatting.DARK_RED;
        }
        if (fill < 0.15D) {
            return ChatFormatting.RED;
        }
        if (fill < 0.5D) {
            return ChatFormatting.GOLD;
        }
        return ChatFormatting.GREEN;
    }

    private static String format(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    // ---------------- GeckoLib ----------------

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    @Override
    public double getTick(Object animatable) {
        return this.level == null ? 0.0D : this.level.getGameTime();
    }
}
