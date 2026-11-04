package com.deepspacedeployer.impact;

import com.simibubi.create.content.kinetics.base.BlockBreakingKineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.fluid.SmartFluidTankBehaviour;
import com.simibubi.create.foundation.damageTypes.CreateDamageSources;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.Containers;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Impact motor logic.
 *
 * <p>A motor only cuts when it has rotation, a drill bit mounted on its face, and
 * drilling fluid in its tank. The bit's length sets how far ahead the 3x3 impact face
 * lands, so a long bit reaches the block three ahead while a short one bites the one
 * right in front. Blocks belonging to the physics structure the motor itself is mounted
 * on are never touched.
 */
public class ImpactMotorBlockEntity extends BlockBreakingKineticBlockEntity {

    public static final int TANK_CAPACITY = 1000;

    /**
     * How far the whole drill punches forward, in pixels. Kept small on purpose: the
     * coupling end sits in the motor's socket, so the travel reads best as a nudge rather
     * than a gap.
     */
    private static final float PUNCH_PIXELS = 2.0f;

    /** Ticks between hits on whatever is standing in the impact face. */
    private static final int ATTACK_INTERVAL = 20;

    /** Damage per hit; Create's drill damage bypasses armour. */
    private static final float ATTACK_DAMAGE = 12.0f;

    /** Hits needed by bit length (short, medium, long) for the stone and deepslate bands. */
    private static final int[] STONE_HITS = {3, 2, 1};
    private static final int[] DEEPSLATE_HITS = {8, 4, 2};

    /** Swing rate relative to the motor's base rate, indexed by bit length. */
    private static final float[] BIT_STRIKE_SPEED = {0f, 1.4f, 1.0f, 0.8f};

    /** Refresh interval for the cross-structure target scan (ticks). */
    private static final int CROSS_SCAN_INTERVAL = 5;

    private SmartFluidTankBehaviour tank;
    /** Consecutive hits landed on each block face the drill is working on. */
    private final Map<BlockPos, Integer> hitCount = new HashMap<>();
    /** Fractional swing accumulator, so bit speed multipliers come out exact. */
    private float strikeProgress = 0f;
    private final List<BlockPos> crossTargets = new ArrayList<>();
    private int crossScanTimer = 0;
    private boolean onStructure = false;
    /** The drill bit screwed onto the front, as an item. */
    private ItemStack installedBit = ItemStack.EMPTY;
    /** Fractions of a mB owed to fluid consumption. */
    private float fluidDebt = 0f;
    /** Synced to the client so the bit renderer and the strike sound stay in step. */
    private boolean working = false;

    public ImpactMotorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        setLazyTickRate(20);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        behaviours.add(tank = new SmartFluidTankBehaviour(SmartFluidTankBehaviour.INPUT, this, 1, TANK_CAPACITY, false)
                .allowInsertion()
                .forbidExtraction());
    }

    /**
     * Fluid is accepted on the four faces around the block; the back is the shaft and the
     * front is the bit mount.
     */
    public IFluidHandler getFluidHandler(Direction side) {
        if (tank == null || side == null) {
            return null;
        }
        Direction facing = getBlockState().getValue(ImpactMotorBlock.FACING);
        if (side.getAxis() == facing.getAxis()) {
            return null;
        }
        return tank.getCapability();
    }

    public MotorTier getTier() {
        return ((ImpactMotorBlock) getBlockState().getBlock()).getTier();
    }

    @Override
    protected boolean shouldRun() {
        // Create's single-block routine never runs; tickMotor() handles the 3x3 face.
        return false;
    }

    @Override
    protected BlockPos getBreakingPos() {
        Direction facing = getBlockState().getValue(ImpactMotorBlock.FACING);
        return worldPosition.relative(facing, 2);
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) {
            return;
        }
        tickMotor();
    }

    private void tickMotor() {
        MotorTier tier = getTier();
        Direction facing = getBlockState().getValue(ImpactMotorBlock.FACING);
        float speed = Math.abs(getSpeed());

        int bitLength = getBitLength();
        if (bitLength <= 0 || overStressed || speed < tier.minimumSpeed() || !hasFluid()) {
            stopDrilling();
            setWorking(false);
            fluidDebt = 0f;
            return;
        }

        onStructure = SableCompat.isInSubLevel(level, worldPosition);
        BlockPos planeCenter = worldPosition.relative(facing, bitLength + 1);
        Set<BlockPos> targets = collectTargets(planeCenter, facing);

        // drop hit counters for anything that is no longer a valid target
        Iterator<Map.Entry<BlockPos, Integer>> it = hitCount.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Integer> entry = it.next();
            if (!targets.contains(entry.getKey())) {
                level.destroyBlockProgress(breakerId, entry.getKey(), -1);
                it.remove();
            }
        }

        // The machine is working as long as it is powered and fed, whether or not anything is in
        // front of it: it keeps knocking and drinking, and only the bite needs a block to land on.
        setWorking(true);

        // Like Create's mechanical drill: one swing of the drill is one mining hit, and the
        // bit's length decides how often it swings relative to the motor's speed.
        long basePeriod = Math.max(1L, (long) strikePeriod(speed, tier));
        if (level.getGameTime() % basePeriod == 0L) {
            strikeProgress += strikeSpeed(bitLength);
        }
        while (strikeProgress >= 1.0f) {
            strikeProgress -= 1.0f;
            strike(targets, bitLength);
            playStrikeSound(tier, planeCenter, speed);
            hurtEntitiesInFront(planeCenter);
        }
        // drilling fluid is burnt by the second the whole time the machine is running
        consumeFluid();
    }

    /** One swing: every block in the impact face takes a single hit. */
    private void strike(Set<BlockPos> targets, int bitLength) {
        for (BlockPos target : targets) {
            BlockState state = level.getBlockState(target);
            float hardness = state.getDestroySpeed(level, target);
            if (!canBreak(state, hardness)) {
                continue;
            }
            int needed = requiredHits(hardness, bitLength);
            int hits = hitCount.merge(target, 1, Integer::sum);
            if (hits >= needed) {
                hitCount.remove(target);
                level.destroyBlockProgress(breakerId, target, -1);
                breakAt(target, state);
            } else {
                // map the hit count onto the 1..9 crack overlay
                level.destroyBlockProgress(breakerId, target, Math.min(9, 1 + hits * 8 / needed));
            }
        }
    }

    /**
     * Hits a block takes, by bit length: a short bit chews through soft ground but struggles
     * with hard rock, a long bit is the other way round.
     *
     * <pre>
     *           soft  stone  deepslate
     * short       1      3          8
     * medium      1      2          4
     * long        1      1          2
     * </pre>
     */
    public static int requiredHits(float hardness, int bitLength) {
        int index = Mth.clamp(bitLength - 1, 0, 2);
        if (hardness <= 0.8f) {
            return 1;                       // grass, dirt, sand
        }
        if (hardness <= 2.2f) {
            return STONE_HITS[index];       // stone, cobble, most ores
        }
        if (hardness <= 6.0f) {
            return DEEPSLATE_HITS[index];   // deepslate, harder ores
        }
        return DEEPSLATE_HITS[index] * 4;   // obsidian and friends
    }

    /** Swing rate multiplier of a bit: short swings fastest, long slowest. */
    public static float strikeSpeed(int bitLength) {
        return bitLength >= 1 && bitLength <= 3 ? BIT_STRIKE_SPEED[bitLength] : 1.0f;
    }

    /** Ticks between swings for the currently mounted bit. */
    public float effectiveStrikePeriod() {
        return strikePeriod(Math.abs(getSpeed()), getTier()) / strikeSpeed(getBitLength());
    }

    // ---------------------------------------------------------------- mounted bit

    public ItemStack getInstalledBit() {
        return installedBit;
    }

    /** 0 when no bit is mounted, otherwise the bit's reach in blocks. */
    public int getBitLength() {
        return installedBit.getItem() instanceof DrillBitBlockItem bit ? bit.getLength() : 0;
    }

    /**
     * Swaps the mounted bit with whatever the player holds: a bit goes on (replacing and
     * returning any previous one), an empty hand takes it off. Modelled on the offroad
     * wheel mount so the gesture matches the rest of the pack.
     */
    public ItemInteractionResult switchBit(Player player, ItemStack held) {
        if (!held.isEmpty() && !(held.getItem() instanceof DrillBitBlockItem)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        ItemStack previous = installedBit;
        installedBit = held.isEmpty() ? ItemStack.EMPTY : held.copyWithCount(1);
        if (!held.isEmpty() && !player.hasInfiniteMaterials()) {
            held.shrink(1);
        }
        if (!previous.isEmpty()) {
            player.getInventory().placeItemBackInInventory(previous);
        }
        setChanged();
        notifyUpdate();
        level.playSound(null, worldPosition,
                installedBit.isEmpty() ? SoundEvents.ITEM_PICKUP : SoundEvents.ITEM_FRAME_ADD_ITEM,
                SoundSource.PLAYERS, 0.75f, 0.8f + level.random.nextFloat() * 0.4f);
        return ItemInteractionResult.CONSUME;
    }

    /**
     * Forward offset of the whole drill in pixels: zero at rest, peaking at
     * {@link #PUNCH_PIXELS} on each strike. The strike rate follows the motor speed, and the
     * server plays a matching knock, so the two line up without extra packets.
     */
    public float punchPixels(float partialTick) {
        if (!working || level == null) {
            return 0f;
        }
        float period = effectiveStrikePeriod();
        float phase = (level.getGameTime() % (int) period + partialTick) / period;
        // snap forward quickly, ease back for the rest of the cycle
        float curve = phase < 0.15f ? phase / 0.15f : (1f - phase) / 0.85f;
        return Mth.clamp(curve, 0f, 1f) * PUNCH_PIXELS;
    }

    private Set<BlockPos> collectTargets(BlockPos planeCenter, Direction facing) {
        Set<BlockPos> targets = new HashSet<>();
        Direction[] perpendicular = perpendiculars(facing);
        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                BlockPos target = planeCenter.relative(perpendicular[0], a).relative(perpendicular[1], b);
                if (isOwnStructure(target)) {
                    continue;
                }
                if (canBreakAt(target)) {
                    targets.add(target);
                }
            }
        }
        if (SableCompat.isAvailable()) {
            if (crossScanTimer-- <= 0) {
                crossScanTimer = CROSS_SCAN_INTERVAL;
                crossTargets.clear();
                SableCompat.collectCrossStructureTargets(level, planeCenter, facing, this::canBreakAt, crossTargets);
            }
            for (BlockPos target : crossTargets) {
                if (!isOwnStructure(target)) {
                    targets.add(target);
                }
            }
        }
        return targets;
    }

    /** Two unit directions spanning the plane the impact face covers. */
    public static Direction[] perpendiculars(Direction facing) {
        return switch (facing.getAxis()) {
            case X -> new Direction[]{Direction.UP, Direction.NORTH};
            case Y -> new Direction[]{Direction.NORTH, Direction.EAST};
            case Z -> new Direction[]{Direction.UP, Direction.EAST};
        };
    }

    /**
     * Blocks of the physics structure carrying this motor are off limits, so a drill never
     * eats the vehicle it is bolted to. In the open world nothing is excluded.
     */
    private boolean isOwnStructure(BlockPos pos) {
        return onStructure && SableCompat.isSameStructure(level, worldPosition, pos);
    }

    public boolean canBreakAt(BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return canBreak(state, state.getDestroySpeed(level, pos));
    }

    /** Breaks the block and drops its loot, reusing Create's drop handling. */
    private void breakAt(BlockPos pos, BlockState state) {
        level.playSound(null, pos, state.getSoundType(level, pos, null).getBreakSound(),
                SoundSource.BLOCKS, 0.5f, 0.9f);
        BlockPos previous = breakingPos;
        breakingPos = pos;
        try {
            onBlockBroken(state);
        } finally {
            breakingPos = previous;
        }
        setChanged();
    }

    /**
     * Anything standing in front of a running drill gets hit. Once a second, everything
     * living within the impact face takes {@link #ATTACK_DAMAGE}, using Create's own
     * mechanical drill damage type — which is on the {@code bypasses_armor} tag, so armour
     * does not help.
     */
    private void hurtEntitiesInFront(BlockPos planeCenter) {
        if (level.getGameTime() % ATTACK_INTERVAL != 0L) {
            return;
        }
        AABB hitBox = new AABB(planeCenter).inflate(1.8);
        DamageSource source = CreateDamageSources.drill(level);
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, hitBox)) {
            entity.hurt(source, ATTACK_DAMAGE);
        }
    }

    private boolean hasFluid() {
        return tank != null && !tank.getPrimaryHandler().getFluidInTank(0).isEmpty();
    }

    /**
     * Draws the drilling fluid by the second (see {@link MotorTier#FLUID_PER_SECOND}).
     * The amount is accumulated in fractions of a mB and drawn in whole units, so a
     * running drill sips steadily instead of jumping a mB every five ticks.
     */
    private void consumeFluid() {
        if (tank == null) {
            return;
        }
        fluidDebt += MotorTier.FLUID_PER_SECOND / 20.0f;
        int whole = (int) fluidDebt;
        if (whole <= 0) {
            return;
        }
        FluidStack drained = tank.getPrimaryHandler().drain(whole, IFluidHandler.FluidAction.EXECUTE);
        fluidDebt -= drained.getAmount();
    }

    public boolean isWorking() {
        return working;
    }

    private void setWorking(boolean nowWorking) {
        if (working == nowWorking) {
            return;
        }
        working = nowWorking;
        // Only flips when the drill starts or stops biting, so this stays cheap.
        notifyUpdate();
    }

    /** Ticks between hammer blows; the faster the shaft, the quicker the knocking. */
    public static float strikePeriod(float speed, MotorTier tier) {
        float ratio = Math.max(speed, 1.0f) / tier.ratedSpeed();
        return Mth.clamp(4.0f / Math.max(ratio, 0.25f), 3.0f, 16.0f);
    }

    /** Called once per swing, so the knock lines up with the hit by construction. */
    private void playStrikeSound(MotorTier tier, BlockPos impactCenter, float speed) {
        long tick = level.getGameTime();
        // cycle the pitch a little so the knocks read as a rattle rather than a beep
        float pitch = 1.05f + (tick % 3L) * 0.12f;
        level.playSound(null, impactCenter, SoundEvents.METAL_PRESSURE_PLATE_CLICK_ON,
                SoundSource.BLOCKS, 0.45f, pitch);
    }

    private void stopDrilling() {
        if (hitCount.isEmpty()) {
            return;
        }
        for (BlockPos pos : hitCount.keySet()) {
            level.destroyBlockProgress(breakerId, pos, -1);
        }
        hitCount.clear();
    }

    @Override
    public void remove() {
        stopDrilling();
        // never swallow a mounted bit when the motor is broken
        if (level != null && !level.isClientSide && !installedBit.isEmpty()) {
            Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5,
                    worldPosition.getZ() + 0.5, installedBit);
            installedBit = ItemStack.EMPTY;
        }
        super.remove();
    }

    @Override
    public float calculateStressApplied() {
        lastStressApplied = getTier().stressImpactPerRpm();
        return lastStressApplied;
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
        if (installedBit.isEmpty()) {
            tooltip.add(Component.translatable("deepspacedeployer.goggles.no_bit").withStyle(ChatFormatting.RED));
        } else {
            tooltip.add(installedBit.getHoverName().copy().withStyle(ChatFormatting.GREEN));
        }
        if (tank != null) {
            FluidStack fluid = tank.getPrimaryHandler().getFluidInTank(0);
            tooltip.add(Component.translatable("deepspacedeployer.goggles.fluid",
                            fluid.getAmount(), TANK_CAPACITY)
                    .withStyle(fluid.isEmpty() ? ChatFormatting.RED : ChatFormatting.AQUA));
        }
        return true;
    }

    @Override
    public void write(CompoundTag compound, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(compound, registries, clientPacket);
        compound.putInt("CrossScanTimer", crossScanTimer);
        compound.putBoolean("Working", working);
        compound.put("Bit", installedBit.saveOptional(registries));
    }

    @Override
    protected void read(CompoundTag compound, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(compound, registries, clientPacket);
        crossScanTimer = compound.getInt("CrossScanTimer");
        working = compound.getBoolean("Working");
        installedBit = ItemStack.parseOptional(registries, compound.getCompound("Bit"));
        hitCount.clear();
        crossTargets.clear();
    }
}

