package com.deepspacedeployer.impact;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import dev.ryanhcode.sable.api.block.BlockSubLevelAssemblyListener;
import dev.ryanhcode.sable.api.block.BlockSubLevelCollisionShape;

/**
 * The hull core: the console a ship is flown from.
 *
 * <p>It is one block carrying a three block long desk, so it sits along the spine of a hull with its
 * screen facing whichever way the pilot wants. It computes nothing on its own - a pair of thruster
 * nozzles does not make a flight computer - and everything once thrusters are wired to it with the
 * neutrino connector. Right-click to arm or stand it down.
 *
 * <p>The desk is longer than the block it is placed from, so its solid is the desk rather than the
 * cell - otherwise a captain would walk through the ends of their own console. Not the desk's box,
 * though: the desk itself, measured on the sixteenth grid the game keeps shapes on, a cell being
 * solid when any part of the model passes through it. The console has legs with room between them and
 * a space under the desk, and those are open in the shape because they are open in the model - the
 * same rule, and the same table, as the flight control computer that wears this same console. The
 * table is {@code tools/ConsoleShape.java}'s output, pasted in whole: change the model with
 * {@code tools/import_hull_core.ps1} and rerun the tool rather than editing numbers here.
 *
 * <p><b>Why the desk is three cells and not one.</b> A shape that reaches out of its own cell is
 * collided with, but it cannot be <i>aimed</i> at: Minecraft walks a ray cell by cell and asks each
 * cell it passes through for its block's shape, so the ends of a one cell console - lying in cells
 * that hold no block at all - are nothing to look at, nothing to click and nothing to mine. A captain
 * had to stand at the middle of their own console to use it. So the desk is placed as the three cells
 * it always was: {@link Part#MAIN} in the middle, an end on either side. The ends draw nothing (the
 * middle draws the whole desk, so the model is unchanged) and collide with nothing - the middle's
 * shape covers the whole desk exactly as before - but each end answers for its own slice of the
 * shape, and that is what makes the ends of the console ordinary parts of the world to aim at, click
 * and mine.
 *
 * <p>The four ways round are one turn each, read from this block's own blockstate - which says
 * {@code "y": 180} and the like, the same quarter turns the flight control computer spells out as
 * quaternions. Where that block is turned by its top as well, this one is not: a hull core sits on a
 * deck, and the four points of the compass are all the ways a deck has.
 *
 * <p>On a ship the desk is declared through {@link BlockSubLevelCollisionShape} too. A hull's collider
 * is a grid of whole cells, and a shape that is not exactly a block is written into that grid as a
 * corner - a collision with a point in it, which is what the console used to be on a ship: something
 * walked through, with a speck where it stood. Sable's own way of being told what a block collides as
 * on a sub-level gives the desk its whole cell instead, and every cell of the three says so, which is
 * as much as a grid of cells can say. Entities still collide with the desk itself either way.
 */
public class HullCoreBlock extends Block
        implements EntityBlock, BlockSubLevelAssemblyListener, BlockSubLevelCollisionShape {

    /** Which way the console faces. Only the four ways round; the desk lies along it. */
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    /** Which of the desk's three cells this block is. */
    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);

    /** The three cells of the desk: the one it was placed from, and its two ends. */
    public enum Part implements StringRepresentable {
        /** The cell the block was placed from: the console proper, with the screen and the wiring. */
        MAIN("main"),
        /** One of the two ends of the desk. Which cell that is depends on the way round - see below. */
        END_ONE("end_one"),
        /** The other end. */
        END_TWO("end_two");

        private final String name;

        Part(String name) {
            this.name = name;
        }

        /**
         * How far this cell stands from the middle one, in blocks along the way the console faces.
         *
         * <p>The desk reaches the same distance either way - a whisker under one and a half blocks
         * from the middle of the block it was placed from, which is what the model's asymmetric ends
         * come to once it is centred - so the three cells it covers are the middle one and the two
         * either side, whichever way round it stands.
         */
        public int offset() {
            return switch (this) {
                case MAIN -> 0;
                case END_ONE -> -1;
                case END_TWO -> 1;
            };
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /** The ways round, in the order the tool writes the turns: north, east, south, west. */
    private static final Direction[] FACINGS =
            {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    // --8<-- console shape: written by tools\ConsoleShape.java, do not edit by hand
    /** The console itself, in sixteenths of a block: x0 y0 z0 x1 y1 z1 per box. */
    private static final int[] SHAPE = {
            0, 0, -14, 2, 1, 30,
            14, 0, -14, 16, 1, 30,
            0, 1, -15, 2, 2, 0,
            14, 1, -15, 16, 2, 0,
            0, 1, 0, 16, 2, 2,
            0, 1, 2, 2, 2, 21,
            14, 1, 2, 16, 2, 21,
            0, 1, 21, 16, 2, 23,
            0, 1, 23, 2, 2, 31,
            14, 1, 23, 16, 2, 31,
            0, 2, -15, 2, 3, -12,
            14, 2, -15, 16, 3, -12,
            2, 2, -8, 14, 3, 4,
            1, 2, 4, 15, 3, 6,
            2, 2, 6, 14, 3, 10,
            1, 2, 10, 15, 3, 12,
            2, 2, 12, 14, 3, 14,
            0, 2, 14, 14, 3, 21,
            2, 2, 21, 14, 3, 28,
            0, 2, 28, 16, 3, 30,
            0, 2, 30, 2, 3, 31,
            14, 2, 30, 16, 3, 31,
            0, 3, -15, 2, 4, -13,
            14, 3, -15, 16, 4, -13,
            2, 3, -9, 14, 4, 4,
            1, 3, 4, 15, 4, 6,
            2, 3, 6, 14, 4, 10,
            1, 3, 10, 15, 4, 12,
            2, 3, 12, 14, 4, 13,
            0, 3, 13, 14, 4, 22,
            2, 3, 22, 14, 4, 29,
            0, 3, 29, 16, 4, 31,
            0, 4, -15, 2, 5, -13,
            14, 4, -15, 16, 5, -13,
            2, 4, -9, 14, 5, -6,
            3, 4, -6, 4, 5, 28,
            12, 4, -6, 13, 5, -4,
            12, 4, -4, 14, 5, 4,
            1, 4, 4, 2, 5, 6,
            12, 4, 4, 15, 5, 6,
            12, 4, 6, 14, 5, 10,
            1, 4, 10, 2, 5, 12,
            12, 4, 10, 15, 5, 12,
            12, 4, 12, 14, 5, 28,
            0, 4, 13, 2, 5, 22,
            2, 4, 28, 14, 5, 29,
            0, 4, 29, 16, 5, 31,
            0, 5, -15, 2, 6, -13,
            14, 5, -15, 16, 6, -13,
            2, 5, -9, 14, 6, -7,
            3, 5, -7, 4, 6, 14,
            12, 5, -7, 13, 6, -4,
            12, 5, -4, 14, 6, 4,
            -1, 5, 4, 2, 6, 6,
            12, 5, 4, 17, 6, 6,
            -1, 5, 6, 1, 6, 10,
            12, 5, 6, 14, 6, 10,
            15, 5, 6, 17, 6, 10,
            -1, 5, 10, 2, 6, 12,
            12, 5, 10, 17, 6, 12,
            12, 5, 12, 14, 6, 28,
            0, 5, 13, 2, 6, 14,
            0, 5, 14, 4, 6, 16,
            0, 5, 16, 2, 6, 19,
            3, 5, 16, 4, 6, 19,
            0, 5, 19, 4, 6, 21,
            0, 5, 21, 2, 6, 22,
            3, 5, 21, 4, 6, 29,
            12, 5, 28, 13, 6, 29,
            0, 5, 29, 16, 6, 31,
            0, 6, -15, 2, 7, -13,
            14, 6, -15, 16, 7, -13,
            2, 6, -9, 14, 7, -7,
            3, 6, -7, 4, 7, 14,
            12, 6, -7, 13, 7, -4,
            12, 6, -4, 14, 7, 4,
            -1, 6, 4, 2, 7, 5,
            12, 6, 4, 17, 7, 5,
            0, 6, 5, 2, 7, 6,
            12, 6, 5, 16, 7, 6,
            0, 6, 6, 1, 7, 10,
            12, 6, 6, 14, 7, 10,
            15, 6, 6, 16, 7, 10,
            0, 6, 10, 2, 7, 12,
            12, 6, 10, 16, 7, 12,
            12, 6, 12, 14, 7, 28,
            0, 6, 14, 4, 7, 16,
            3, 6, 16, 4, 7, 19,
            0, 6, 19, 4, 7, 21,
            3, 6, 21, 4, 7, 29,
            12, 6, 28, 13, 7, 29,
            0, 6, 29, 16, 7, 31,
            0, 7, -15, 2, 8, -13,
            14, 7, -15, 16, 8, -13,
            2, 7, -9, 14, 8, -7,
            3, 7, -7, 4, 8, 29,
            12, 7, -7, 13, 8, -4,
            12, 7, -4, 14, 8, 1,
            12, 7, 1, 16, 8, 3,
            12, 7, 3, 14, 8, 4,
            15, 7, 3, 16, 8, 4,
            -1, 7, 4, 2, 8, 5,
            12, 7, 4, 17, 8, 5,
            0, 7, 5, 2, 8, 6,
            12, 7, 5, 16, 8, 6,
            0, 7, 6, 1, 8, 10,
            12, 7, 6, 14, 8, 10,
            15, 7, 6, 16, 8, 10,
            0, 7, 10, 2, 8, 12,
            12, 7, 10, 16, 8, 12,
            12, 7, 12, 14, 8, 13,
            12, 7, 13, 13, 8, 29,
            0, 7, 29, 16, 8, 31,
            0, 8, -15, 2, 9, -13,
            14, 8, -15, 16, 9, -13,
            10, 8, -10, 12, 9, -9,
            2, 8, -9, 14, 9, -6,
            3, 8, -6, 4, 9, 29,
            12, 8, -6, 13, 9, -4,
            12, 8, -4, 14, 9, 1,
            12, 8, 1, 16, 9, 3,
            12, 8, 3, 14, 9, 4,
            15, 8, 3, 16, 9, 4,
            -1, 8, 4, 2, 9, 5,
            12, 8, 4, 17, 9, 5,
            0, 8, 5, 2, 9, 6,
            12, 8, 5, 16, 9, 6,
            0, 8, 6, 1, 9, 10,
            12, 8, 6, 14, 9, 10,
            15, 8, 6, 16, 9, 10,
            0, 8, 10, 2, 9, 12,
            12, 8, 10, 16, 9, 12,
            12, 8, 12, 14, 9, 13,
            12, 8, 13, 13, 9, 14,
            12, 8, 14, 14, 9, 19,
            12, 8, 19, 13, 9, 29,
            0, 8, 29, 16, 9, 31,
            0, 9, -15, 2, 10, -12,
            14, 9, -15, 16, 10, -12,
            10, 9, -10, 12, 10, -9,
            2, 9, -9, 14, 10, -3,
            3, 9, -3, 4, 10, 14,
            12, 9, -3, 14, 10, 1,
            12, 9, 1, 16, 10, 3,
            12, 9, 3, 14, 10, 4,
            15, 9, 3, 16, 10, 4,
            -1, 9, 4, 2, 10, 5,
            12, 9, 4, 17, 10, 5,
            0, 9, 5, 2, 10, 6,
            12, 9, 5, 16, 10, 6,
            0, 9, 6, 1, 10, 10,
            12, 9, 6, 14, 10, 10,
            15, 9, 6, 16, 10, 10,
            0, 9, 10, 2, 10, 12,
            12, 9, 10, 16, 10, 12,
            12, 9, 12, 14, 10, 28,
            2, 9, 14, 4, 10, 28,
            3, 9, 28, 4, 10, 29,
            12, 9, 28, 13, 10, 29,
            0, 9, 29, 16, 10, 31,
            0, 10, -15, 2, 11, -9,
            14, 10, -15, 16, 11, -9,
            10, 10, -10, 12, 11, -9,
            2, 10, -9, 14, 11, -1,
            3, 10, -1, 4, 11, 13,
            12, 10, -1, 14, 11, 4,
            -1, 10, 4, 2, 11, 5,
            12, 10, 4, 17, 11, 5,
            0, 10, 5, 2, 11, 6,
            12, 10, 5, 16, 11, 6,
            0, 10, 6, 1, 11, 10,
            12, 10, 6, 14, 11, 10,
            15, 10, 6, 16, 11, 10,
            0, 10, 10, 2, 11, 12,
            12, 10, 10, 16, 11, 12,
            12, 10, 12, 14, 11, 29,
            2, 10, 13, 4, 11, 29,
            0, 10, 29, 16, 11, 31,
            0, 11, -15, 2, 12, -7,
            14, 11, -15, 16, 12, -7,
            2, 11, -7, 14, 12, 2,
            3, 11, 2, 4, 12, 13,
            12, 11, 2, 14, 12, 4,
            -1, 11, 4, 2, 12, 5,
            12, 11, 4, 17, 12, 5,
            0, 11, 5, 2, 12, 6,
            12, 11, 5, 16, 12, 6,
            0, 11, 6, 1, 12, 10,
            12, 11, 6, 14, 12, 10,
            15, 11, 6, 16, 12, 10,
            0, 11, 10, 2, 12, 12,
            12, 11, 10, 16, 12, 12,
            0, 11, 12, 1, 12, 13,
            12, 11, 12, 14, 12, 13,
            0, 11, 13, 4, 12, 15,
            12, 11, 13, 13, 12, 14,
            12, 11, 14, 14, 12, 16,
            2, 11, 15, 4, 12, 28,
            11, 11, 16, 14, 12, 19,
            12, 11, 19, 14, 12, 28,
            2, 11, 28, 14, 12, 29,
            0, 11, 29, 16, 12, 31,
            0, 12, -13, 2, 13, -5,
            14, 12, -13, 16, 13, -5,
            0, 12, -5, 16, 13, -4,
            2, 12, -4, 14, 13, 4,
            -1, 12, 4, 2, 13, 6,
            3, 12, 4, 4, 13, 13,
            12, 12, 4, 13, 13, 14,
            14, 12, 4, 17, 13, 6,
            -1, 12, 6, 1, 13, 10,
            15, 12, 6, 17, 13, 10,
            -1, 12, 10, 2, 13, 12,
            14, 12, 10, 17, 13, 12,
            0, 12, 12, 1, 13, 13,
            0, 12, 13, 4, 13, 15,
            12, 12, 14, 14, 13, 16,
            2, 12, 15, 4, 13, 25,
            10, 12, 16, 14, 13, 19,
            12, 12, 19, 14, 13, 25,
            2, 12, 25, 14, 13, 28,
            0, 12, 28, 16, 13, 31,
            0, 13, -10, 2, 14, -2,
            14, 13, -10, 16, 14, -2,
            4, 13, -3, 5, 14, -2,
            12, 13, -3, 13, 14, -2,
            2, 13, -2, 14, 14, 4,
            1, 13, 4, 15, 14, 6,
            2, 13, 6, 14, 14, 10,
            1, 13, 10, 15, 14, 12,
            2, 13, 12, 14, 14, 25,
            0, 13, 25, 16, 14, 31,
            0, 14, -8, 2, 15, 0,
            14, 14, -8, 16, 15, 0,
            0, 14, 0, 16, 15, 16,
            0, 14, 16, 13, 15, 19,
            14, 14, 16, 16, 15, 19,
            0, 14, 19, 16, 15, 29,
            0, 14, 29, 2, 15, 31,
            14, 14, 29, 16, 15, 31,
            0, 15, -6, 2, 16, 3,
            14, 15, -6, 16, 16, 3,
            0, 15, 3, 4, 16, 5,
            12, 15, 3, 16, 16, 5,
            0, 15, 5, 2, 16, 24,
            14, 15, 5, 16, 16, 24,
            4, 15, 13, 11, 16, 21,
            0, 15, 24, 4, 16, 26,
            12, 15, 24, 16, 16, 26,
            0, 15, 26, 2, 16, 29,
            14, 15, 26, 16, 16, 29
    };

    /** The turn for each orientation, as the matrix it is. */
    private static final int[][] TURNS = {
            {-1, 0, 0, 0, 1, 0, 0, 0, -1},   // facing=north
            {0, 0, 1, 0, 1, 0, -1, 0, 0},   // facing=east
            {1, 0, 0, 0, 1, 0, 0, 0, 1},   // facing=south
            {0, 0, -1, 0, 1, 0, 1, 0, 0}   // facing=west
    };
    // --8<-- end console shape

    /** The whole desk for each of the four ways round, turned once when the class loads. */
    private static final VoxelShape[] SOLIDS = buildSolids();

    /**
     * Each cell's slice of the desk: the part of it that falls in that cell, moved onto it and cut to
     * it. The middle cell still reports the whole desk - a console placed before it ever had ends, or
     * one placed where the ends would not fit, is still a single cell and has to collide as the whole
     * desk - and the ends report their own slices, which is what lets them be aimed at at all.
     */
    private static final VoxelShape[][] CELLS = buildCells();

    public HullCoreBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH)
                .setValue(PART, Part.MAIN));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    /**
     * Puts the two ends of the desk down, where the world has room for them.
     *
     * <p>Called when the console is placed, and again when one is loaded - a console from a world
     * saved before the ends existed gets them the first time its chunk is read, so an old one ends up
     * as ordinary to aim at as a new one. Where the world has no room (a console in a one cell hole)
     * nothing is put down, and the block stays what it always was: one cell colliding as the whole
     * desk, with the ends of it out of reach of a click.
     */
    public static void putEnds(Level level, BlockPos pos, BlockState state) {
        if (level.isClientSide || state.getValue(PART) != Part.MAIN) {
            return;
        }
        Direction facing = state.getValue(FACING);
        for (Part part : new Part[]{Part.END_ONE, Part.END_TWO}) {
            BlockPos at = pos.relative(facing, part.offset());
            BlockState there = level.getBlockState(at);
            if (there.isAir() || there.canBeReplaced()) {
                level.setBlock(at, state.setValue(PART, part), Block.UPDATE_ALL);
            }
        }
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer,
                            ItemStack stack) {
        putEnds(level, pos, state);
    }

    /**
     * The middle of the console this cell belongs to. Any of the three cells answers with the same
     * position, so a click anywhere on the desk reaches the one block entity that flies the ship -
     * the multi-tool leans on this to open the settings from either end of it.
     */
    public static BlockPos mainOf(BlockState state, BlockPos pos) {
        return pos.relative(state.getValue(FACING), -state.getValue(PART).offset());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (!(level.getBlockEntity(mainOf(state, pos)) instanceof HullCoreBlockEntity core)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        // one click, one meaning: it arms the ship, or it stands it down. Everything else a captain can
        // change about how a ship is flown lives on the settings screen behind the multi-tool, where it
        // is a number that can be read rather than a mode that has to be remembered
        core.toggle(player);
        return InteractionResult.SUCCESS;
    }

    /**
     * Mining any cell of the console takes the whole console out.
     *
     * <p>The middle is the one that drops, wherever the pick went in: a captain mining the end of
     * their own desk means to pick the desk up, not to take a leg off it. The other cells go quietly
     * - no drops, no cascade of item entities - and the console lands where the captain was working.
     */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            Part part = state.getValue(PART);
            BlockPos mainPos = mainOf(state, pos);
            if (part == Part.MAIN) {
                clearQuietly(level, state, mainPos, Part.END_ONE);
                clearQuietly(level, state, mainPos, Part.END_TWO);
            } else {
                // the end the pick is in, and the far end, go by hand; the middle falls as anything
                // else does, so the item, the tool and anything on it are all Minecraft's business
                clearQuietly(level, state, mainPos, part);
                clearQuietly(level, state, mainPos, part == Part.END_ONE ? Part.END_TWO : Part.END_ONE);
                BlockState main = level.getBlockState(mainPos);
                if (main.is(this) && main.getValue(PART) == Part.MAIN) {
                    level.destroyBlock(mainPos, !player.isCreative(), player);
                }
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** Takes one cell of this console out the way the rest of it wants: no drops, and no rumour. */
    private static void clearQuietly(Level level, BlockState state, BlockPos mainPos, Part part) {
        BlockPos at = mainPos.relative(state.getValue(FACING), part.offset());
        BlockState there = level.getBlockState(at);
        if (there.is(state.getBlock()) && there.getValue(PART) == part) {
            // tell the clients, tell the neighbours, but drop nothing
            level.setBlock(at, Blocks.AIR.defaultBlockState(),
                    Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        }
    }

    /**
     * An end of the desk is only an end while the middle is still there. The middle does not depend
     * on the ends - a console standing where they would not fit is still a console - so this only
     * ever takes an orphaned end away.
     */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour,
                                     LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        if (state.getValue(PART) == Part.MAIN) {
            return state;
        }
        BlockState main = level.getBlockState(mainOf(state, pos));
        if (!main.is(this) || main.getValue(PART) != Part.MAIN
                || main.getValue(FACING) != state.getValue(FACING)) {
            return Blocks.AIR.defaultBlockState();
        }
        return state;
    }

    // ---------------------------------------------------------------- the shape

    /** The desk, not the cell - for picking as much as for walking into. */
    private static VoxelShape solidOf(BlockState state) {
        return SOLIDS[slot(state.getValue(FACING))];
    }

    /** Where this facing sits in the table above, which walks north, east, south, west. */
    private static int slot(Direction facing) {
        return switch (facing) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            default -> 3;
        };
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos,
                                  CollisionContext context) {
        if (state.getValue(PART) == Part.MAIN) {
            return solidOf(state);
        }
        return CELLS[slot(state.getValue(FACING))][state.getValue(PART).ordinal()];
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                           CollisionContext context) {
        // the middle's shape is the whole desk, so an end has nothing of its own to add
        return state.getValue(PART) == Part.MAIN ? solidOf(state) : Shapes.empty();
    }

    /**
     * What this block collides as on a ship. The same desk, said in the one place Sable looks - and
     * every cell says it whole, since a grid of cells has no finer way to hold a desk.
     */
    @Override
    public VoxelShape getSubLevelCollisionShape(BlockGetter level, BlockState state) {
        return state.getValue(PART) == Part.MAIN ? solidOf(state) : Shapes.block();
    }

    /** The middle draws the whole desk; the ends draw nothing, because the middle already has. */
    @Override
    public RenderShape getRenderShape(BlockState state) {
        return state.getValue(PART) == Part.MAIN ? RenderShape.MODEL : RenderShape.INVISIBLE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        // an end is a cell of the console, not a console: one block entity per desk, in the middle
        return state.getValue(PART) == Part.MAIN ? new HullCoreBlockEntity(pos, state) : null;
    }

    /**
     * The table above, as shapes: one box per run of cells, each run turned by its orientation's
     * matrix. A quarter turn maps a box onto a box, so the eight corners carried through and the
     * extremes of each kept is the exact answer rather than a fitting.
     */
    private static VoxelShape[] buildSolids() {
        VoxelShape[] solids = new VoxelShape[4];
        for (int slot = 0; slot < solids.length; slot++) {
            VoxelShape shape = Shapes.empty();
            for (int at = 0; at < SHAPE.length; at += 6) {
                shape = Shapes.or(shape, box(TURNS[slot], at));
            }
            solids[slot] = shape;
        }
        return solids;
    }

    /** One box of the table, turned about the block's centre by the orientation's matrix. */
    private static VoxelShape box(int[] turn, int at) {
        int[] b = turnedBox(turn, at);
        return Shapes.box((b[0] + 8) / 16.0, (b[1] + 8) / 16.0, (b[2] + 8) / 16.0,
                (b[3] + 8) / 16.0, (b[4] + 8) / 16.0, (b[5] + 8) / 16.0);
    }

    /** The same box as extremes in sixteenths about the block's centre, which the cells are cut from. */
    private static int[] turnedBox(int[] turn, int at) {
        int[] lo = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] hi = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (int corner = 0; corner < 8; corner++) {
            int x = ((corner & 1) == 0 ? SHAPE[at] : SHAPE[at + 3]) - 8;
            int y = ((corner & 2) == 0 ? SHAPE[at + 1] : SHAPE[at + 4]) - 8;
            int z = ((corner & 4) == 0 ? SHAPE[at + 2] : SHAPE[at + 5]) - 8;
            int[] turned = {
                    turn[0] * x + turn[1] * y + turn[2] * z,
                    turn[3] * x + turn[4] * y + turn[5] * z,
                    turn[6] * x + turn[7] * y + turn[8] * z};
            for (int side = 0; side < 3; side++) {
                lo[side] = Math.min(lo[side], turned[side]);
                hi[side] = Math.max(hi[side], turned[side]);
            }
        }
        return new int[]{lo[0], lo[1], lo[2], hi[0], hi[1], hi[2]};
    }

    /** Every cell of every way round, built once. */
    private static VoxelShape[][] buildCells() {
        VoxelShape[][] cells = new VoxelShape[4][Part.values().length];
        for (int slot = 0; slot < cells.length; slot++) {
            for (Part part : Part.values()) {
                cells[slot][part.ordinal()] = cellShape(TURNS[slot], FACINGS[slot], part);
            }
        }
        return cells;
    }

    /**
     * One cell's slice of the desk: every box of the whole shape moved off the middle cell onto this
     * one and cut to it along the way the console faces, the boxes that end up outside left out.
     *
     * <p>Only that one axis is cut, because that is the only one the three cells are laid out along.
     * The desk is a whisker wider than its cell - a sixteenth either side, the model reaching a hair
     * past the grid - and a whisker of it is not worth losing from the ends of the shape: the middle
     * keeps it, and an end's slice is a slice of the same desk.
     */
    private static VoxelShape cellShape(int[] turn, Direction facing, Part part) {
        int shift = part.offset();
        double dx = facing.getStepX() * shift;
        double dz = facing.getStepZ() * shift;
        boolean alongX = facing.getAxis() == Direction.Axis.X;
        VoxelShape shape = Shapes.empty();
        for (int at = 0; at < SHAPE.length; at += 6) {
            int[] b = turnedBox(turn, at);
            double x0 = (b[0] + 8) / 16.0 - dx;
            double y0 = (b[1] + 8) / 16.0;
            double z0 = (b[2] + 8) / 16.0 - dz;
            double x1 = (b[3] + 8) / 16.0 - dx;
            double y1 = (b[4] + 8) / 16.0;
            double z1 = (b[5] + 8) / 16.0 - dz;
            if (alongX) {
                x0 = Math.max(0.0, x0);
                x1 = Math.min(1.0, x1);
            } else {
                z0 = Math.max(0.0, z0);
                z1 = Math.min(1.0, z1);
            }
            if (x0 >= x1 || y0 >= y1 || z0 >= z1) {
                continue;
            }
            shape = Shapes.or(shape, Shapes.box(x0, y0, z0, x1, y1, z1));
        }
        return shape;
    }

    /**
     * The ship has been assembled, or picked up and put down, and every block in it moved.
     *
     * <p>The wiring is a list of positions, and positions of a hull that has just been moved
     * somewhere else are the positions of nothing at all - so a core wired up in the hangar would
     * find its thrusters missing the moment the ship was assembled, and quietly fly nothing. The
     * whole structure moves by one offset, so the wires move by the same offset and are right again.
     *
     * <p>No care is needed for the moment in between: the move is one pass inside one tick, so no
     * tick of this block's own runs while the wiring is pointing at the old addresses.
     */
    @Override
    public void afterMove(ServerLevel originLevel, ServerLevel resultingLevel, BlockState state,
                          BlockPos oldPos, BlockPos newPos) {
        if (oldPos.equals(newPos)) {
            return;
        }
        if (resultingLevel.getBlockEntity(newPos) instanceof HullCoreBlockEntity core) {
            core.shiftedBy(newPos.subtract(oldPos));
        }
    }
}
