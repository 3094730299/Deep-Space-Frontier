package com.deepspacedeployer.impact;

import com.simibubi.create.AllItems;
import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.damageTypes.CreateDamageSources;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Containers;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.Mth;

import java.util.List;
import java.util.Locale;

/**
 * The chainsaw bar: a vertical plate that reaches forward from the sawmill engine, driven through
 * a shaft on its side and cutting with a chain hung on it.
 *
 * <p>Its bar is length adjustable, and every bite goes through the log it reaches along the bar
 * and brings down the whole tree that log belongs to, exactly like the flat blade does.
 */
public class ChainBarBlockEntity extends KineticBlockEntity {

    public static final int MIN_LENGTH = 1;
    public static final int MAX_LENGTH = 8;

    /** Shaft speed under which the chain will not bite. */
    private static final float MIN_SPEED = 16.0f;

    /** Stress the bar takes per RPM. */
    private static final float STRESS_IMPACT = 8.0f;

    /** A chainsaw bites harder than a flat blade: this much damage every second. */
    /** Damage per second, quoted the way the sawmill engines are. */
    private static final float DAMAGE_PER_SECOND = 58.0f;

    private ItemStack chain = ItemStack.EMPTY;
    private int length = 4;
    /** Fractional length while the side shaft winds the bar in or out. */
    private double lengthExact = 4.0;
    private float chainPhase = 0f;

    public ChainBarBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    public ItemStack getChain() {
        return chain;
    }

    /** Bar length in blocks, from the mount outwards. */
    public int getLength() {
        return length;
    }

    public Direction facing() {
        return getBlockState().getValue(ChainBarBlock.FACING);
    }

    /** Where the nth link sits along the bar, 0 to 1 from the engine outwards, for the renderer. */
    public float chainOffset(float partialTick) {
        return Mth.frac(chainPhase + partialTick * chainSpeed());
    }

    /** Links per block of bar, matching the link model's length. */
    public static final int LINKS_PER_BLOCK = 4;

    private float chainSpeed() {
        return driveSpeed() * 0.01f * 360.0f / 60.0f / 20.0f;
    }

    /**
     * Shaft speed turning the chain. The bar runs off a shaft on either of its sides, and falls
     * back to the engine it is mounted on, so fitting one on a working sawmill is enough to saw.
     */
    private float driveSpeed() {
        float own = Math.abs(getSpeed());
        if (own >= MIN_SPEED) {
            return own;
        }
        SawmillEngineBlockEntity engine = engineBehind();
        return engine == null ? own : Math.abs(engine.getSpeed());
    }

    /** The engine this bar is mounted on, however long its body is. */
    private SawmillEngineBlockEntity engineBehind() {
        Direction back = facing().getOpposite();
        for (int step = 1; step <= 3; step++) {
            if (level.getBlockEntity(worldPosition.relative(back, step)) instanceof SawmillEngineBlockEntity engine) {
                return engine;
            }
        }
        return null;
    }

    /**
     * A chain hangs on the bar, and an empty hand takes the chain off first and the bare bar after
     * that. The length is not a wrench gesture any more: it is wound in and out by turning the
     * bar's own side shaft, so a hand crank will do it and so will a gearbox.
     */
    public ItemInteractionResult use(ItemStack held, Player player) {
        if (level == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        boolean chainInHand = held.getItem() instanceof ChainItem;
        if (level.isClientSide) {
            return chainInHand || held.isEmpty()
                    ? ItemInteractionResult.SUCCESS
                    : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (chainInHand) {
            if (!chain.isEmpty()) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            chain = held.copyWithCount(1);
            if (!player.hasInfiniteMaterials()) {
                held.shrink(1);
            }
            setChanged();
            notifyUpdate();
            playFitSound(true);
            return ItemInteractionResult.CONSUME;
        }
        if (!held.isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!chain.isEmpty()) {
            player.getInventory().placeItemBackInInventory(chain);
            chain = ItemStack.EMPTY;
            setChanged();
            notifyUpdate();
            playFitSound(false);
            return ItemInteractionResult.CONSUME;
        }
        // bare bar: hand it back and take it off the machine
        player.getInventory().placeItemBackInInventory(new ItemStack(ImpactDrillRegistry.CHAIN_BAR.get()));
        level.destroyBlock(worldPosition, false);
        AllSoundEvents.WRENCH_REMOVE.playOnServer(level, worldPosition, 1.0f, 0.9f);
        return ItemInteractionResult.CONSUME;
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
        chainPhase += chainSpeed();
        if (level.isClientSide) {
            return;
        }
        windLength();
        if (chain.isEmpty()) {
            return;
        }
        if (driveSpeed() < MIN_SPEED || isStalled()) {
            return;
        }
        hurtEntitiesAlong();
        if (level.getGameTime() % bitePeriod() != 0L) {
            return;
        }
        bite();
    }

    /**
     * The bar winds in and out on its own side shaft: turn that shaft one way and the bar grows,
     * turn it the other way and it shortens, at one block per second per 64 RPM. A hand crank on
     * the side is enough to set the length by hand; a gearbox sets it faster. Nothing turns, so
     * nothing changes, which is how the length stays where it was put.
     */
    private void windLength() {
        float speed = getSpeed();
        if (Math.abs(speed) < 0.01f) {
            return;
        }
        lengthExact = Math.max(MIN_LENGTH, Math.min(MAX_LENGTH, lengthExact + speed / 64.0 / 20.0));
        int rounded = (int) Math.round(lengthExact);
        if (rounded != length) {
            length = rounded;
            setChanged();
            notifyUpdate();
            level.playSound(null, worldPosition, SoundEvents.ITEM_FRAME_ROTATE_ITEM,
                    SoundSource.BLOCKS, 0.5f, 0.9f + level.random.nextFloat() * 0.2f);
        }
    }

    /** True when whatever is driving the bar is overstressed and has stopped turning it. */
    private boolean isStalled() {
        SawmillEngineBlockEntity engine = engineBehind();
        return overStressed || (engine != null && engine.isOverStressed());
    }

    /** Ticks between bites: the mounted engine's own time, shortened by the drive speed. */
    private long bitePeriod() {
        SawmillEngineBlockEntity engine = engineBehind();
        float seconds = SawmillTuning.SECONDS_PER_BITE[engineSize(engine)]
                / SawmillTuning.efficiency(driveSpeed(), ratedSpeed(engine));
        return Math.max(1L, (long) (seconds * 20.0f));
    }

    private int engineSize(SawmillEngineBlockEntity engine) {
        return engine == null ? MIN_LENGTH : engine.engineSize();
    }

    private float ratedSpeed(SawmillEngineBlockEntity engine) {
        return engine == null ? SawmillTuning.REFERENCE_SPEED : engine.ratedSpeed();
    }

    /**
     * Anything the bar runs through is cut apart every tick, over the bar's own length and a
     * little either side of it. The target's invulnerability timer is cleared first, so no hit is
     * swallowed by the damage cooldown and the whole {@link #DAMAGE_PER_SECOND} lands every time.
     */
    private void hurtEntitiesAlong() {
        // once a second, with the invulnerability timer cleared, so the whole second's damage lands
        if (level.getGameTime() % SawmillTuning.DAMAGE_INTERVAL != 0L) {
            return;
        }
        Direction facing = facing();
        AABB box = new AABB(worldPosition).inflate(0.5, 0.5, 0.5);
        for (int step = 1; step < length; step++) {
            box = box.minmax(new AABB(worldPosition.relative(facing, step)).inflate(0.5, 0.5, 0.5));
        }
        DamageSource source = level.damageSources().mobAttack(null);
        boolean flinch = true;
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box)) {
            SawmillTuning.applyDamage(entity, source, DAMAGE_PER_SECOND, flinch);
        }
    }

    /**
     * One bite: every log the bar runs through, along its whole length. A log that belongs to a
     * tree brings the tree down with it; a log in something built by a player is just that block,
     * since the bar is only cutting the line it passes through.
     */
    private void bite() {
        Direction facing = facing();
        for (int step = 0; step < length; step++) {
            SawmillTuning.cut(level, worldPosition.relative(facing, step));
        }
    }

    @Override
    public boolean isSpeedRequirementFulfilled() {
        return driveSpeed() >= MIN_SPEED;
    }

    @Override
    public float calculateStressApplied() {
        lastStressApplied = STRESS_IMPACT;
        return lastStressApplied;
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        tooltip.add(Component.translatable("deepspacedeployer.goggles.bar_length", length).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(chain.isEmpty()
                        ? "deepspacedeployer.goggles.bar_no_chain"
                        : "deepspacedeployer.goggles.bar_chain")
                .withStyle(chain.isEmpty() ? ChatFormatting.RED : ChatFormatting.GREEN));
        if (!chain.isEmpty()) {
            float seconds = SawmillTuning.SECONDS_PER_BITE[engineSize(engineBehind())]
                    / SawmillTuning.efficiency(driveSpeed(), ratedSpeed(engineBehind()));
            tooltip.add(Component.translatable("deepspacedeployer.goggles.saw_time",
                            String.format(Locale.ROOT, "%.2f", seconds))
                    .withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("deepspacedeployer.goggles.saw_damage",
                            String.format(Locale.ROOT, "%.1f", DAMAGE_PER_SECOND))
                    .withStyle(ChatFormatting.GRAY));
        }
        return true;
    }

    @Override
    public void remove() {
        if (level != null && !level.isClientSide && !chain.isEmpty()) {
            Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5,
                    worldPosition.getZ() + 0.5, chain);
            chain = ItemStack.EMPTY;
        }
        super.remove();
    }

    @Override
    public void write(CompoundTag compound, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(compound, registries, clientPacket);
        compound.put("Chain", chain.saveOptional(registries));
        compound.putInt("BarLength", length);
    }

    @Override
    protected void read(CompoundTag compound, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(compound, registries, clientPacket);
        chain = ItemStack.parseOptional(registries, compound.getCompound("Chain"));
        if (compound.contains("BarLength")) {
            length = Mth.clamp(compound.getInt("BarLength"), MIN_LENGTH, MAX_LENGTH);
        }
    }
}
