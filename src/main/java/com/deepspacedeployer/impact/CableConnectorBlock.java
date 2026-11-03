package com.deepspacedeployer.impact;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.world.phys.BlockHitResult;

/**
 * One end of a power cable. Two of these, linked with a cable, pass Forge Energy between wherever
 * they are bolted - including between two Sable physics structures, which is what nothing else in
 * the pack can do. The cable is the same idea as Simulated's rope connector, except the thing
 * running along it is electricity rather than a physical strand.
 */
public class CableConnectorBlock extends Block implements EntityBlock {

    /** The way the socket points: the face it was placed against, so it can hang off any surface. */
    public static final DirectionProperty FACING = BlockStateProperties.FACING;

    public CableConnectorBlock(Properties properties) {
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

    /**
     * Sneak-clicking a linked connector cuts the cable. Everything else falls through, so the
     * cable item gets its turn at linking two ends up.
     */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack heldItem, BlockState state, Level level, BlockPos pos,
                                             Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (player.isShiftKeyDown()
                && level.getBlockEntity(pos) instanceof CableConnectorBlockEntity cable
                && cable.hasPartner()) {
            if (!level.isClientSide) {
                cable.unlink();
            }
            return ItemInteractionResult.SUCCESS;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CableConnectorBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                 BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return (lvl, pos, blockState, be) -> {
            if (be instanceof CableConnectorBlockEntity cable) {
                cable.tick();
            }
        };
    }
}
