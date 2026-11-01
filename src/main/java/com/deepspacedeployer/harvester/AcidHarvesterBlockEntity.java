package com.deepspacedeployer.harvester;

import com.deepspacedeployer.Config;
import com.deepspacedeployer.registry.ModBlockEntities;
import com.deepspacedeployer.registry.ModBlocks;
import com.deepspacedeployer.registry.ModItems;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

/**
 * 酸蚀采集器方块实体。
 *
 * <ul>
 *   <li>应力：{@code stress = 16 × speed}（Create 用 stressImpact 表现，这里返回 16）</li>
 *   <li>转速 ≥ {@code min_speed} 才工作；范围半径随转速在 3~10 之间线性变化</li>
 *   <li>只挖 {@code acid_sediment}，1 块 = 1 个「酸蚀沉积物粉尘」</li>
 *   <li>缓存 64 个，满了<b>停止采集</b>；两侧可被漏斗/传送带抽走；右键可手动取</li>
 * </ul>
 */
public class AcidHarvesterBlockEntity extends KineticBlockEntity implements MenuProvider {

    private final ItemStackHandler buffer = new ItemStackHandler(1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stack.is(ModItems.ACID_SEDIMENT_DUST.get());
        }

        @Override
        public int getSlotLimit(int slot) {
            return Config.HARVESTER_BUFFER.get();
        }

        @Override
        protected void onContentsChanged(int slot) {
            AcidHarvesterBlockEntity.this.setChanged();
        }
    };

    public AcidHarvesterBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ACID_HARVESTER.get(), pos, state);
    }

    public ItemStackHandler buffer() {
        return buffer;
    }

    /** 缓存是否已满 */
    private boolean bufferFull() {
        ItemStack stack = buffer.getStackInSlot(0);
        int cap = Config.HARVESTER_BUFFER.get();
        return !stack.isEmpty() && stack.getCount() >= cap;
    }

    /** 覆盖 Create 的应力影响：1024 su / 64 rpm = 16 */
    @Override
    public float calculateStressApplied() {
        return (float) Config.HARVESTER_STRESS_COEFFICIENT.get().doubleValue();
    }

    /** 当前转速（取绝对值） */
    public float currentSpeed() {
        return Math.abs(this.getSpeed());
    }

    /** 转速 → 采集半径 */
    public int collectRadius() {
        double min = Config.HARVESTER_MIN_SPEED.get();
        double max = Config.HARVESTER_MAX_SPEED.get();
        double r0 = Config.HARVESTER_MIN_RADIUS.get();
        double r1 = Config.HARVESTER_MAX_RADIUS.get();
        double speed = Math.max(min, Math.min(max, currentSpeed()));
        double t = max > min ? (speed - min) / (max - min) : 0.0D;
        return (int) Math.floor(r0 + (r1 - r0) * t);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level == null || this.level.isClientSide) {
            return;
        }
        if (this.getSpeed() == 0 || this.isOverStressed()) {
            return;
        }
        if (currentSpeed() < Config.HARVESTER_MIN_SPEED.get().floatValue()) {
            return;
        }
        if (bufferFull()) {
            return;                                  // 满了就停，不丢东西
        }
        if (this.level.getGameTime() % Math.max(1, Config.HARVESTER_WORK_INTERVAL.get()) != 0) {
            return;
        }
        harvest();
    }

    private void harvest() {
        int radius = collectRadius();
        int budget = Math.max(1, Config.HARVESTER_BLOCKS_PER_WORK.get()) + (int) (currentSpeed() / 64.0F);
        BlockPos center = this.worldPosition;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-radius, -radius, -radius),
                                                    center.offset(radius, radius, radius))) {
            if (budget <= 0 || bufferFull()) {
                return;
            }
            double distSq = center.distSqr(pos);
            if (distSq > (double) radius * radius) {
                continue;
            }
            if (!this.level.getBlockState(pos).is(ModBlocks.ACID_SEDIMENT.get())) {
                continue;
            }
            this.level.removeBlock(pos, false);
            addDust();
            budget--;
        }
    }

    private void addDust() {
        ItemStack dust = new ItemStack(ModItems.ACID_SEDIMENT_DUST.get());
        ItemStack rest = buffer.insertItem(0, dust, false);
        if (!rest.isEmpty() && this.level instanceof ServerLevel server) {
            // 理论上不会发生（满了会停），保险起见吐到地上
            net.minecraft.world.level.block.Block.popResource(server, worldPosition.above(), rest);
        }
        setChanged();
    }

    // ---------------- 输出面（FACING 的左右两侧） ----------------

    public boolean isOutputSide(@Nullable Direction side) {
        if (side == null) {
            return false;
        }
        Direction facing = this.getBlockState().getValue(AcidHarvesterBlock.FACING);
        return side == facing.getClockWise() || side == facing.getCounterClockWise();
    }

    // ---------------- 存档 ----------------

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.put("Buffer", buffer.serializeNBT(registries));
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("Buffer")) {
            buffer.deserializeNBT(registries, tag.getCompound("Buffer"));
        }
    }

    // ---------------- 菜单 ----------------

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.deepspacedeployer.acid_harvester");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new AcidHarvesterMenu(id, inventory, buffer);
    }
}
