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
 * Impact motor: the powered half of the drill. Takes rotation on the back, feeds on
 * fluid from its sides, and needs a {@link DrillBitBlock} mounted on the front before
 * it will do anything.
 */
public class ImpactMotorBlock extends DirectionalKineticBlock implements IBE<ImpactMotorBlockEntity> {

    private final MotorTier tier;

    public ImpactMotorBlock(Properties properties, MotorTier tier) {
        super(properties);
        this.tier = tier;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    public MotorTier getTier() {
        return tier;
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

    /**
     * Mounts or removes a drill bit, the same gesture an offroad wheel mount uses for
     * tyres: hold a bit to fit it, empty hand to take it off.
     */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack heldItem, BlockState state, Level level, BlockPos pos,
                                             Player player, InteractionHand hand, BlockHitResult hitResult) {
        return onBlockEntityUseItemOn(level, pos,
                motor -> motor.switchBit(player, heldItem));
    }

    @Override
    public Class<ImpactMotorBlockEntity> getBlockEntityClass() {
        return ImpactMotorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends ImpactMotorBlockEntity> getBlockEntityType() {
        return ImpactDrillRegistry.IMPACT_MOTOR_BE.get();
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        IBE.onRemove(state, level, pos, newState);
    }
}
