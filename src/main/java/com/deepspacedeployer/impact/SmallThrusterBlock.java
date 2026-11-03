package com.deepspacedeployer.impact;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.server.level.ServerLevel;

import dev.ryanhcode.sable.api.block.BlockSubLevelAssemblyListener;

/**
 * A small thruster: a nozzle that pushes the hull it is bolted to, with a throat that swings.
 *
 * <p>The nozzle points along {@code FACING}, at the face it was placed against, and the hull is
 * pushed the other way - so a thruster stuck on the back of a ship drives it forward. It only does
 * anything as part of a physics structure; standing on the ground it is a lump of metal.
 *
 * <p>The block model is only the part of the thruster that does not move: the base and the bolts.
 * The housing that turns and the throat that tilts are drawn by {@code SmallThrusterRenderer}, which
 * is the only way a model can move at all - a block model is baked once and cannot be turned by
 * anything. Which is also why there is no lit state here: firing shows up as a glow at the mouth of
 * the throat, and the throat is not this model's to light.
 *
 * <p>On its own it answers to redstone, which is enough to test one or to fly by hand. Once a hull
 * core is wired to it the core takes over and the redstone is ignored, because two pilots on one
 * ship is one too many.
 */
public class SmallThrusterBlock extends Block implements EntityBlock, BlockSubLevelAssemblyListener {

    /** The way the nozzle points. The hull is pushed the opposite way. */
    public static final DirectionProperty FACING = BlockStateProperties.FACING;

    public SmallThrusterBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SmallThrusterBlockEntity(pos, state);
    }

    /** The ship moved, so the position of the core that flies this moved with it. */
    @Override
    public void afterMove(ServerLevel originLevel, ServerLevel resultingLevel, BlockState state,
                          BlockPos oldPos, BlockPos newPos) {
        if (oldPos.equals(newPos)) {
            return;
        }
        if (resultingLevel.getBlockEntity(newPos) instanceof SmallThrusterBlockEntity thruster) {
            thruster.shiftedBy(newPos.subtract(oldPos));
        }
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                 BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return (lvl, pos, blockState, be) -> {
            if (be instanceof SmallThrusterBlockEntity thruster) {
                thruster.tick();
            }
        };
    }
}
