package com.deepspacedeployer.nuclear;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.level.LevelReader;
import com.simibubi.create.content.kinetics.base.IRotate;

/**
 * 核燃料棒存储仓：1 格方块，正面朝玩家。
 *
 * <ul>
 *   <li>正面：不可导出电力；其余五面可接电线（M2 里注册 FE 能力时按面过滤）</li>
 *   <li>左右两侧：可接 Create 传动杆（M6）</li>
 *   <li>内部 6 个燃料槽 + long 电力缓存（M2/M3）</li>
 * </ul>
 */
public class NuclearFuelStorageBlock extends Block implements EntityBlock, IRotate {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final MapCodec<NuclearFuelStorageBlock> CODEC =
            simpleCodec(NuclearFuelStorageBlock::new);

    public NuclearFuelStorageBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    /** 传动杆接在正面的左右两侧 */
    public static Direction[] shaftFaces(BlockState state) {
        Direction facing = state.getValue(FACING);
        return new Direction[]{facing.getClockWise(), facing.getCounterClockWise()};
    }

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        for (Direction d : shaftFaces(state)) {
            if (d == face) {
                return true;
            }
        }
        return false;
    }

    /** 旋转轴 = 左右两侧那条水平轴（与正面垂直） */
    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(FACING).getClockWise().getAxis();
    }

    /** 传动杆接入的侧面（给护目镜/提示用） */
    public static boolean isShaftSide(BlockState state, Direction side) {
        return hasAny(state, side);
    }

    private static boolean hasAny(BlockState state, Direction side) {
        Direction facing = state.getValue(FACING);
        return side == facing.getClockWise() || side == facing.getCounterClockWise();
    }

    /** 放置时正面朝玩家 */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    /** 发电结算在方块实体的 tick 里，必须提供 ticker */
    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                 BlockEntityType<T> type) {
        return (lvl, pos, st, be) -> {
            if (be instanceof NuclearFuelStorageBlockEntity storage) {
                storage.tick();
            }
        };
    }

    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state,
                                                                   net.minecraft.world.level.Level level,
                                                                   BlockPos pos,
                                                                   net.minecraft.world.entity.player.Player player,
                                                                   net.minecraft.world.phys.BlockHitResult hit) {
        if (!level.isClientSide
                && level.getBlockEntity(pos) instanceof NuclearFuelStorageBlockEntity storage
                && player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
            serverPlayer.openMenu(storage, pos);
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new NuclearFuelStorageBlockEntity(pos, state);
    }
}
