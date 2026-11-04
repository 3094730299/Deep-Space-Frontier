package com.deepspacedeployer.impact;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A chair at a console: sit in it, take the controls, and fly the ship by looking where you want to
 * go and working the throttles with your other hand.
 *
 * <p>It is a chair and nothing else - the flying is the hull core's, and the chair is how a pilot
 * tells one which seat they are in and which way they are looking. Right-click to sit; the chair
 * finds the nearest armed console within reach on its own, so a cockpit does not need wiring.
 */
public class ControlSeatBlock extends Block implements EntityBlock {

    /** Which way the seat faces, so a chair can be placed looking down a cockpit. */
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    /** The chair: a seat a little over half a block high with a back, and walkable round. */
    private static final VoxelShape SHAPE = Block.box(1.0, 0.0, 1.0, 15.0, 10.0, 15.0);

    public ControlSeatBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        // facing the player who placed it, as a chair at a desk does
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                           CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof ControlSeatBlockEntity seat) {
            ControlSeatEntity chair = new ControlSeatEntity(ImpactDrillRegistry.CONTROL_SEAT_ENTITY.get(), level);
            chair.setSeat(pos);
            chair.moveTo(pos.getX() + 0.5, pos.getY() + 0.25, pos.getZ() + 0.5, 0.0f, 0.0f);
            level.addFreshEntity(chair);
            player.startRiding(chair);
            seat.sit(player);
            say(player, "deepspacedeployer.seat.sat");
        }
        return InteractionResult.SUCCESS;
    }

    private static void say(Player player, String key) {
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable(key, "ALT"), true);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ControlSeatBlockEntity(pos, state);
    }

    /** Standing up (or breaking the chair) leaves the chair empty for the next pilot. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof ControlSeatBlockEntity seat) {
            seat.stand();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
