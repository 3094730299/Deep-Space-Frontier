package com.deepspacedeployer.impact;

import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A chainsaw bar mounted on a sawmill engine. Like a real bar it stands on edge, so its chain
 * runs in a vertical loop and the sprocket that drives it turns about a horizontal axle: the
 * power comes in through the sides of the bar, not through the engine.
 *
 * <p>Right-clicking with a wrench lengthens or shortens the bar (sneak to let Create's wrench
 * have it), a chain is hung on it, and an empty hand takes the chain off first and the bar after
 * that.
 */
public class ChainBarBlock extends DirectionalKineticBlock implements IBE<ChainBarBlockEntity> {

    public ChainBarBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    /** The bar turns about the axis across its length, which is where the shaft connects. */
    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        Direction facing = state.getValue(FACING);
        // a bar only means anything lying on its side, and getClockWise throws on up/down, which
        // Create would hit the moment it tried to propagate rotation into one
        return facing.getAxis().isVertical() ? Direction.Axis.X : facing.getClockWise().getAxis();
    }

    @Override
    public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction face) {
        return face.getAxis() == getRotationAxis(state);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction preferred = getPreferredFacing(context);
        if (preferred == null || context.getPlayer() == null || !context.getPlayer().isShiftKeyDown()) {
            Direction facing = preferred == null
                    ? context.getNearestLookingDirection().getOpposite()
                    : preferred.getOpposite();
            return defaultBlockState().setValue(FACING, level(facing, context));
        }
        return defaultBlockState().setValue(FACING, level(context.getNearestLookingDirection(), context));
    }

    /** Placement never produces a bar standing on end: it could not be driven that way. */
    private static Direction level(Direction facing, BlockPlaceContext context) {
        return facing.getAxis().isVertical() ? context.getHorizontalDirection().getOpposite() : facing;
    }

    @Override
    public IRotate.SpeedLevel getMinimumRequiredSpeedLevel() {
        return IRotate.SpeedLevel.NONE;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack heldItem, BlockState state, Level level, BlockPos pos,
                                             Player player, InteractionHand hand, BlockHitResult hitResult) {
        return onBlockEntityUseItemOn(level, pos, bar -> bar.use(heldItem, player));
    }

    @Override
    public Class<ChainBarBlockEntity> getBlockEntityClass() {
        return ChainBarBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends ChainBarBlockEntity> getBlockEntityType() {
        return ImpactDrillRegistry.CHAIN_BAR_BE.get();
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        IBE.onRemove(state, level, pos, newState);
    }
}
