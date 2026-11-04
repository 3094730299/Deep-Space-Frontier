package com.deepspacedeployer.impact;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.damageTypes.CreateDamageSources;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sawmill logic: a rotary saw that slices wood in the plane of its mounted blade.
 *
 * <p>The blade sits one block past the end of the engine body and is centred on the engine
 * axis, so the cutting plane moves out with the engine size. The blade's own size sets how
 * wide a disc is swept: 1 block across, a 5-block cross, or a full 3x3.
 */
public class SawmillEngineBlockEntity extends KineticBlockEntity {

    /** Anything in the blade's circle is hit this often, like the impact drill. */
    private static final int ATTACK_INTERVAL = 20;

    private ItemStack installedBlade = ItemStack.EMPTY;
    private float spin = 0f;
    /** Bites each log in reach has taken; a log gives way on the fourth. */
    private final Map<BlockPos, Integer> bites = new HashMap<>();

    public SawmillEngineBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    public ItemStack getInstalledBlade() {
        return installedBlade;
    }

    /** 0 when no blade is mounted, otherwise its size in blocks. */
    public int getBladeSize() {
        return installedBlade.getItem() instanceof SawBladeItem blade ? blade.getSize() : 0;
    }

    /**
     * Where the blade's centre is: right up against the engine, one cell out for the short engine
     * and one cell further for each size above it. The short engine occupies its own cell, so that
     * is as close as the blade can sit.
     */
    public BlockPos bladeCenter() {
        Direction facing = getBlockState().getValue(SawmillEngineBlock.FACING);
        return worldPosition.relative(facing, Math.max(1, engineSize() - 1));
    }

    /** Body length of the engine this entity belongs to. */
    public int engineSize() {
        return getBlockState().getBlock() instanceof SawmillEngineBlock engine ? engine.getSize() : 1;
    }

    /** The blade's reach in blocks: a wider blade sweeps a wider circle. */
    public double bladeRadius() {
        int size = getBladeSize();
        return size >= 1 && size <= 3 ? SawmillTuning.CUT_RADIUS[size] : 0.0;
    }

    /**
     * How much faster than its rating the shaft is turning. Cutting and the bite both follow it,
     * so overdriving an engine is worth the extra stress.
     */
    public float efficiency() {
        return SawmillTuning.efficiency(getSpeed(), getTier().ratedSpeed());
    }

    /** Ticks between two bites: the engine's own time, shortened by any extra shaft speed. */
    private long cutPeriod() {
        int size = engineSize();
        float seconds = SawmillTuning.SECONDS_PER_BITE[size >= 1 && size <= 3 ? size : 1] / efficiency();
        return Math.max(1L, (long) (seconds * 20.0f));
    }

    /** Spin angle in degrees, for the renderer. */
    public float bladeAngle(float partialTick) {
        return spin + partialTick * spinPerTick();
    }

    private float spinPerTick() {
        return getSpeed() * 360.0f / 60.0f / 20.0f;
    }

    /**
     * The one tool slot on the engine: a flat blade or a chain bar. A chain bar is a block of its
     * own, so it is placed in the cell the blade would sit in; the two are alternatives, and the
     * engine hands back whatever it is passed as it swaps.
     *
     * <p>A chain hangs on the bar, so an empty hand takes the chain off first and the bar after
     * that, and the blade when there is neither.
     */
    public ItemInteractionResult useTool(Player player, ItemStack held) {
        if (level == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        BlockPos barPos = bladeCenter();
        ChainBarBlockEntity bar = level.getBlockEntity(barPos) instanceof ChainBarBlockEntity found ? found : null;

        if (held.getItem() instanceof ChainItem || (held.isEmpty() && bar != null && !bar.getChain().isEmpty())) {
            // the chain belongs to the bar; let it answer for itself
            return bar == null
                    ? ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION
                    : bar.use(held, player);
        }
        if (!held.isEmpty() && !(held.getItem() instanceof SawBladeItem)
                && !(held.getItem() instanceof ChainBarItem)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        if (held.getItem() instanceof ChainBarItem) {
            if (bar != null) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            if (!level.getBlockState(barPos).canBeReplaced()) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            returnBlade(player);
            level.setBlockAndUpdate(barPos, ImpactDrillRegistry.CHAIN_BAR.get().defaultBlockState()
                    .setValue(ChainBarBlock.FACING, getBlockState().getValue(SawmillEngineBlock.FACING)));
            if (!player.hasInfiniteMaterials()) {
                held.shrink(1);
            }
            playFitSound(true);
            return ItemInteractionResult.CONSUME;
        }
        if (bar != null) {
            if (!bar.getChain().isEmpty()) {
                // the chain comes off first, as the mounting order works backwards
                return bar.use(ItemStack.EMPTY, player);
            }
            removeBar(player, barPos);
            if (held.isEmpty()) {
                return ItemInteractionResult.CONSUME;
            }
        } else if (held.isEmpty()) {
            returnBlade(player);
            return ItemInteractionResult.CONSUME;
        }
        // mounting a flat blade
        ItemStack previous = installedBlade;
        installedBlade = held.copyWithCount(1);
        if (!player.hasInfiniteMaterials()) {
            held.shrink(1);
        }
        if (!previous.isEmpty()) {
            player.getInventory().placeItemBackInInventory(previous);
        }
        setChanged();
        notifyUpdate();
        playFitSound(true);
        return ItemInteractionResult.CONSUME;
    }

    /** Takes the chain bar off the machine and hands the bar back. */
    private void removeBar(Player player, BlockPos barPos) {
        player.getInventory().placeItemBackInInventory(new ItemStack(ImpactDrillRegistry.CHAIN_BAR.get()));
        level.destroyBlock(barPos, false);
    }

    private void returnBlade(Player player) {
        if (installedBlade.isEmpty()) {
            return;
        }
        player.getInventory().placeItemBackInInventory(installedBlade);
        installedBlade = ItemStack.EMPTY;
        setChanged();
        notifyUpdate();
    }

    private void playFitSound(boolean mounting) {
        level.playSound(null, worldPosition,
                mounting ? SoundEvents.ITEM_FRAME_ADD_ITEM : SoundEvents.ITEM_PICKUP,
                SoundSource.PLAYERS, 0.75f, 0.8f + level.random.nextFloat() * 0.4f);
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null) {
            return;
        }
        if (level.isClientSide) {
            spin += spinPerTick();
            return;
        }
        int bladeSize = getBladeSize();
        if (bladeSize <= 0 || overStressed || Math.abs(getSpeed()) < getTier().minimumSpeed()) {
            return;
        }
        hurtEntitiesAround();
        if (level.getGameTime() % cutPeriod() != 0L) {
            return;
        }
        takeABite();
    }

    /**
     * One bite of the blade: it goes through the log it reaches, and if that log is part of a
     * tree the whole tree comes down with it. A player's log building is not a tree, so only the
     * block the blade actually reached is cut.
     *
     * <p>The disc is swept in the machine's own coordinates, but a machine built into a physics
     * structure has nothing but air there: the tree it is driving through stands out in the world
     * at the mapped position. So each cell is asked whether a log stands at it <em>either</em>
     * way, and the nearest one is then cut through {@link SawmillTuning#cut}, which does the
     * mapping. Testing the local block alone is why a blade on a contraption cut nothing.
     */
    private void takeABite() {
        BlockPos center = bladeCenter();
        double radius = bladeRadius();
        BlockPos nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        int span = (int) Math.ceil(radius);
        for (int a = -span; a <= span; a++) {
            for (int b = -span; b <= span; b++) {
                // only take cells whose centre falls inside the disc, so the blade cuts a circle
                double distance = Math.sqrt(a * a + b * b);
                if (distance > radius || distance >= nearestDistance) {
                    continue;
                }
                BlockPos target = center.offset(a, 0, b);
                if (!SawmillTuning.hasLog(level, target)) {
                    continue;
                }
                nearestDistance = distance;
                nearest = target;
            }
        }
        if (nearest == null) {
            bites.clear();
            return;
        }
        // A log takes four bites now, and the crack lines up with them the way the drill's does.
        int taken = bites.merge(nearest, 1, Integer::sum);
        if (taken < SawmillTuning.BITES_PER_LOG) {
            return;
        }
        bites.remove(nearest);
        if (bites.size() > 32) {
            bites.clear();
        }
        // cut through the world too: on a physics structure the blade's own coordinates show air
        SawmillTuning.cut(level, nearest);
    }

    /**
     * Anything standing in the blade's circle is hit every tick, and the hit clears the target's
     * invulnerability timer first so none of them are swallowed by the damage cooldown. The saw
     * reaches exactly as far as it cuts, and the bite scales with shaft speed the way the cutting
     * does.
     */
    private void hurtEntitiesAround() {
        double radius = bladeRadius();
        if (radius <= 0) {
            return;
        }
        // Damage is quoted per second, so it lands in one lump on the second and the target's
        // invulnerability timer is cleared first: nothing is swallowed by the cooldown.
        if (level.getGameTime() % SawmillTuning.DAMAGE_INTERVAL != 0L) {
            return;
        }
        BlockPos center = bladeCenter();
        AABB box = new AABB(center).inflate(radius + 0.5, 1.0, radius + 0.5);
        DamageSource source = level.damageSources().mobAttack(null);
        float damage = SawmillTuning.DAMAGE_PER_SECOND[engineSize()] * efficiency();
        boolean flinch = true;
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box)) {
            double dx = entity.getX() - (center.getX() + 0.5);
            double dz = entity.getZ() - (center.getZ() + 0.5);
            if (dx * dx + dz * dz > radius * radius) {
                continue;
            }
            SawmillTuning.applyDamage(entity, source, damage, flinch);
        }
    }

    /** Shaft speed this engine is rated at, which sets how quickly a mounted bar saws. */
    public float ratedSpeed() {
        return getTier().ratedSpeed();
    }

    private MotorTier getTier() {
        return getBlockState().getBlock() instanceof SawmillEngineBlock engine ? engine.getTier() : MotorTier.ANDESITE;
    }

    @Override
    public void remove() {
        if (level != null && !level.isClientSide) {
            // the bar is its own block, so it goes with the engine that carried it
            BlockPos barPos = bladeCenter();
            if (level.getBlockState(barPos).getBlock() instanceof ChainBarBlock) {
                level.destroyBlock(barPos, false);
                Containers.dropItemStack(level, barPos.getX() + 0.5, barPos.getY() + 0.5,
                        barPos.getZ() + 0.5, new ItemStack(ImpactDrillRegistry.CHAIN_BAR.get()));
            }
            if (!installedBlade.isEmpty()) {
                Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5,
                        worldPosition.getZ() + 0.5, installedBlade);
                installedBlade = ItemStack.EMPTY;
            }
        }
        super.remove();
    }

    @Override
    public boolean isSpeedRequirementFulfilled() {
        return Math.abs(getSpeed()) >= getTier().ratedSpeed() - 0.1f;
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        MotorTier tier = getTier();
        tooltip.add(Component.translatable("deepspacedeployer.goggles.rating",
                        (int) tier.ratedSpeed(), (int) tier.stressAtRatedSpeed())
                .withStyle(ChatFormatting.GRAY));
        if (installedBlade.isEmpty()) {
            tooltip.add(Component.translatable("deepspacedeployer.goggles.no_blade").withStyle(ChatFormatting.RED));
            return true;
        }
        tooltip.add(installedBlade.getHoverName().copy().withStyle(ChatFormatting.GREEN));
        tooltip.add(Component.translatable("deepspacedeployer.goggles.saw_reach",
                        String.format(java.util.Locale.ROOT, "%.1f", bladeRadius()))
                .withStyle(ChatFormatting.GRAY));
        int size = engineSize();
        tooltip.add(Component.translatable("deepspacedeployer.goggles.saw_time",
                        String.format(java.util.Locale.ROOT, "%.2f",
                                SawmillTuning.SECONDS_PER_BITE[size] / efficiency()))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("deepspacedeployer.goggles.saw_damage",
                        String.format(java.util.Locale.ROOT, "%.1f",
                                SawmillTuning.DAMAGE_PER_SECOND[size] * efficiency()))
                .withStyle(ChatFormatting.GRAY));
        return true;
    }

    @Override
    public void write(CompoundTag compound, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(compound, registries, clientPacket);
        compound.put("Blade", installedBlade.saveOptional(registries));
    }

    @Override
    protected void read(CompoundTag compound, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(compound, registries, clientPacket);
        installedBlade = ItemStack.parseOptional(registries, compound.getCompound("Blade"));
    }

    @Override
    public float calculateStressApplied() {
        lastStressApplied = getTier().stressImpactPerRpm();
        return lastStressApplied;
    }
}
