package com.deepspacedeployer.impact;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The sawmill's numbers and the woodcutting rules the disc blade and the chain bar share.
 */
public final class SawmillTuning {

    /** How far a flat blade reaches, in blocks, indexed by blade size (1, 2, 3 blocks across). */
    public static final double[] CUT_RADIUS = {0.0, 0.6, 1.0, 1.5};

    /** Seconds between two bites at the rated speed, indexed by engine size. */
    public static final float[] SECONDS_PER_BITE = {0f, 1.4f, 0.7f, 0.14f};

    /** Bites a saw needs before a log gives way. */
    public static final int BITES_PER_LOG = 4;

    /** Damage per second at the rated speed, indexed by engine size. */
    public static final float[] DAMAGE_PER_SECOND = {0f, 16.0f, 26.0f, 36.0f};

    /** Saws hit this often: once a second, and the timer is cleared so the whole lot lands. */
    public static final int DAMAGE_INTERVAL = 20;

    /** Shaft speed the times above are quoted at. */
    public static final float REFERENCE_SPEED = 64.0f;

    /**
     * A run of logs larger than this is someone's building rather than a tree; it is still cut
     * where the tool reaches, but not felled as a whole.
     */
    public static final int MAX_TREE = 512;

    private SawmillTuning() {
    }

    /** Clamped speed multiplier: cutting and the bite both follow how fast the shaft turns. */
    public static float efficiency(float speed, float ratedSpeed) {
        return Math.max(0.25f, Math.min(4.0f, Math.abs(speed) / ratedSpeed));
    }

    /**
     * A saw bites every tick, so the target's invulnerability timer is cleared and the hit goes
     * through {@link LivingEntity#hurt} like any other attack. That matters: hurting is where
     * armour, absorption, invulnerability and creative mode are answered for. Writing health
     * directly skipped all of it and let a saw cut down a creative player; Create's own saw damage
     * type also ignores armour, so the saws now use the ordinary melee type instead.
     */
    public static void applyDamage(LivingEntity entity, DamageSource source, float damage, boolean flinch) {
        entity.invulnerableTime = 0;
        entity.hurt(source, damage);
    }

    /**
     * True when a log stands at this position: either right here in the coordinates this machine
     * works in, or out in the world at the position a physics structure's local coordinates map
     * to. A machine built into a structure sees its own cells as air while the tree it is driving
     * through stands at the mapped spot, so every "is there a log here" question asks both. This
     * is what a tool must use to pick its target; testing the local block alone finds nothing on a
     * contraption.
     */
    public static boolean hasLog(Level level, BlockPos pos) {
        if (level.getBlockState(pos).is(BlockTags.LOGS)) {
            return true;
        }
        BlockPos inWorld = SableCompat.localToWorld(level, pos);
        return inWorld != null && !inWorld.equals(pos) && level.getBlockState(inWorld).is(BlockTags.LOGS);
    }

    /**
     * Cuts whatever log stands at this position, in this level or out in the world at the same
     * spot. A machine built into a physics structure keeps its own coordinates, so a saw on a
     * vehicle would otherwise see air where the tree in front of it is standing.
     *
     * @return true when a log was cut
     */
    public static boolean cut(Level level, BlockPos pos) {
        if (level.getBlockState(pos).is(BlockTags.LOGS)) {
            fell(level, pos);
            return true;
        }
        BlockPos inWorld = SableCompat.localToWorld(level, pos);
        if (inWorld == null || inWorld.equals(pos)) {
            return false;
        }
        if (level.getBlockState(inWorld).is(BlockTags.LOGS)) {
            fell(level, inWorld);
            return true;
        }
        return false;
    }

    /** Cuts one log and spills its drops. A physics structure keeps its blocks in its own level
     * rather than a {@link ServerLevel}, so loot tables are not available there: the block is
     * dropped as itself instead of being cast, which is what used to make the saws go quiet the
     * moment a machine was built into a contraption. */
    public static void chop(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.is(BlockTags.LOGS) || !canBreak(level, state, pos)) {
            return;
        }
        if (level instanceof ServerLevel serverLevel) {
            List<ItemStack> drops = Block.getDrops(state, serverLevel, pos, null);
            serverLevel.destroyBlock(pos, false);
            for (ItemStack drop : drops) {
                Block.popResource(serverLevel, pos, drop);
            }
            return;
        }
        level.destroyBlock(pos, false);
        Block.popResource(level, pos, new ItemStack(state.getBlock()));
    }

    /**
     * Collects the run of logs a tool just bit into when it is a tree: a run that reaches leaves.
     * A player's log building normally has no leaves in it, so it is left standing apart from the
     * blocks the tool can actually reach.
     *
     * @return every log of the tree, or null when this is not a tree
     */
    public static List<BlockPos> treeAround(Level level, BlockPos start) {
        List<BlockPos> logs = new ArrayList<>();
        List<BlockPos> queue = new ArrayList<>();
        Set<BlockPos> seen = new LinkedHashSet<>();
        boolean reachesLeaves = false;
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty()) {
            BlockPos pos = queue.remove(queue.size() - 1);
            logs.add(pos);
            if (logs.size() > MAX_TREE) {
                return null;
            }
            for (Direction direction : Direction.values()) {
                BlockPos next = pos.relative(direction);
                if (!seen.add(next)) {
                    continue;
                }
                BlockState state = level.getBlockState(next);
                if (state.is(BlockTags.LEAVES)) {
                    reachesLeaves = true;
                } else if (state.is(BlockTags.LOGS)) {
                    queue.add(next);
                }
            }
        }
        return reachesLeaves ? logs : null;
    }

    /**
     * Fells the tree the tool bit into, if that is what the cut block belongs to, otherwise just
     * the one block.
     */
    public static void fell(Level level, BlockPos cut) {
        List<BlockPos> tree = treeAround(level, cut);
        if (tree == null) {
            chop(level, cut);
            return;
        }
        for (BlockPos pos : tree) {
            chop(level, pos);
        }
    }

    public static boolean canBreak(Level level, BlockState state, BlockPos pos) {
        float hardness = state.getDestroySpeed(level, pos);
        return hardness >= 0 && !state.isAir();
    }
}
