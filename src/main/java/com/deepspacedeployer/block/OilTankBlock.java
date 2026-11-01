package com.deepspacedeployer.block;

import com.deepspacedeployer.blockentity.OilTankBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.jetbrains.annotations.Nullable;

/**
 * 小型油仓。
 *
 * <p>本体（大罐子）由 GeckoLib 的方块实体渲染器画；<b>连接管道架</b>用原版 multipart 模型，
 * 6 个布尔属性表示哪一面有相邻方块 —— 有就在那一面画管道架。</p>
 */
public class OilTankBlock extends Block implements EntityBlock {

    public static final BooleanProperty NORTH = BooleanProperty.create("north");
    public static final BooleanProperty EAST = BooleanProperty.create("east");
    public static final BooleanProperty SOUTH = BooleanProperty.create("south");
    public static final BooleanProperty WEST = BooleanProperty.create("west");
    public static final BooleanProperty UP = BooleanProperty.create("up");
    public static final BooleanProperty DOWN = BooleanProperty.create("down");

    public OilTankBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(NORTH, false).setValue(EAST, false).setValue(SOUTH, false)
                .setValue(WEST, false).setValue(UP, false).setValue(DOWN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST, UP, DOWN);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;   // 整个模型（罐体 + 管道架）都由 GeckoLib 画
    }

    /** 任意相邻方块（非空气）就在那一面显示管道架 */
    private static boolean occupied(BlockGetter level, BlockPos pos, Direction dir) {
        return !level.getBlockState(pos.relative(dir)).isAir();
    }

    private static BlockState withNeighbors(BlockState state, BlockGetter level, BlockPos pos) {
        return state.setValue(NORTH, occupied(level, pos, Direction.NORTH))
                .setValue(EAST, occupied(level, pos, Direction.EAST))
                .setValue(SOUTH, occupied(level, pos, Direction.SOUTH))
                .setValue(WEST, occupied(level, pos, Direction.WEST))
                .setValue(UP, occupied(level, pos, Direction.UP))
                .setValue(DOWN, occupied(level, pos, Direction.DOWN));
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return withNeighbors(this.defaultBlockState(), context.getLevel(), context.getClickedPos());
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide) {
            level.setBlock(pos, withNeighbors(state, level, pos), 2);
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
                                   BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
        if (!level.isClientSide) {
            BlockState updated = withNeighbors(state, level, pos);
            if (updated != state) {
                level.setBlock(pos, updated, 2);
            }
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new OilTankBlockEntity(pos, state);
    }

    /**
     * 掉落：仓里有流体时，掉一个「带流体的油仓物品」（数据组件存 FluidStack），
     * 重新放下会把流体灌回仓里；仓是空的就走原版掉落。
     */
    @Override
    public void playerDestroy(net.minecraft.world.level.Level level, net.minecraft.world.entity.player.Player player,
                              BlockPos pos, BlockState state, @Nullable BlockEntity blockEntity,
                              net.minecraft.world.item.ItemStack tool) {
        if (blockEntity instanceof com.deepspacedeployer.blockentity.OilTankBlockEntity tank) {
            net.neoforged.neoforge.fluids.FluidStack stored = tank.getPendingDrop();
            if (stored.isEmpty()) {
                stored = tank.getTank().getFluid();
            }
            if (!stored.isEmpty()) {
                net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(
                        com.deepspacedeployer.registry.ModItems.OIL_TANK.get());
                stack.set(com.deepspacedeployer.registry.ModDataComponents.TANK_FLUID.get(), stored.copy());
                popResource(level, pos, stack);
                return;
            }
        }
        super.playerDestroy(level, player, pos, state, blockEntity, tool);
    }

    /**
     * 拆仓前：从连通网络里抽出"这一仓应得的那份"流体。
     *
     * <p>必须在这里做，因为 {@code playerDestroy} 时方块已经从世界移除，
     * 网络 BFS 找不到邻居，就只能看到自己那一格（通常已被灌满/掏空而偏差很大）。</p>
     */
    @Override
    public net.minecraft.world.level.block.state.BlockState playerWillDestroy(
            net.minecraft.world.level.Level level, BlockPos pos,
            net.minecraft.world.level.block.state.BlockState state,
            net.minecraft.world.entity.player.Player player) {
        if (!level.isClientSide
                && level.getBlockEntity(pos) instanceof com.deepspacedeployer.blockentity.OilTankBlockEntity tank) {
            com.deepspacedeployer.blockentity.OilTankNetwork net =
                    com.deepspacedeployer.blockentity.OilTankNetwork.of(tank);
            int total = net.getTotalAmount();
            int count = net.tanks().size();
            int share = count > 0 ? total / count : 0;
            if (share > 0) {
                net.neoforged.neoforge.fluids.FluidStack withdrawn =
                        net.drain(share, false);
                tank.setPendingDrop(withdrawn);
                tank.setChanged();
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

}
