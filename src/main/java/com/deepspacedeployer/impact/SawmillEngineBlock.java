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
 * Sawmill engine: a rotary machine that spins a mounted saw blade. The blade mounts on the
 * face it points at, one block past the end of the body, so a longer engine carries its
 * blade further out — the blade is always centred on the engine's axis.
 */
public class SawmillEngineBlock extends DirectionalKineticBlock implements IBE<SawmillEngineBlockEntity> {

    private final MotorTier tier;
    private final int size;

    public SawmillEngineBlock(Properties properties, MotorTier tier, int size) {
        super(properties);
        this.tier = tier;
        this.size = size;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    public MotorTier getTier() {
        return tier;
    }

    /** Body length in blocks, 1 to 3. */
    public int getSize() {
        return size;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction preferred = getPreferredFacing(context);
        if (preferred == null || context.getPlayer() == null || !context.getPlayer().isShiftKeyDown()) {
            Direction facing = preferred == null
                    ? context.getNearestLookingDirection().getOpposite()
                    : preferred.getOpposite();
            return defaultBlockState().setValue(FACING, facing);
        }
        return defaultBlockState().setValue(FACING, context.getNearestLookingDirection());
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(FACING).getAxis();
    }

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face == state.getValue(FACING).getOpposite();
    }

    @Override
    public IRotate.SpeedLevel getMinimumRequiredSpeedLevel() {
        return tier.speedLevel();
    }

    /** Mounts or removes a tool, the same gesture the impact motor uses for drill bits. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack heldItem, BlockState state, Level level, BlockPos pos,
                                             Player player, InteractionHand hand, BlockHitResult hitResult) {
        return onBlockEntityUseItemOn(level, pos, engine -> engine.useTool(player, heldItem));
    }

    @Override
    public Class<SawmillEngineBlockEntity> getBlockEntityClass() {
        return SawmillEngineBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends SawmillEngineBlockEntity> getBlockEntityType() {
        return ImpactDrillRegistry.SAWMILL_BE.get();
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        IBE.onRemove(state, level, pos, newState);
    }
}
