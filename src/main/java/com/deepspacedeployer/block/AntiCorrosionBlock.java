package com.deepspacedeployer.block;

import com.deepspacedeployer.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * 防腐方块：<b>连接纹理</b>版本。
 *
 * <p>4 个布尔属性记录水平四邻有没有同种方块，blockstate 用 multipart 按这 4 位选贴图：
 * 没有邻居的那条边画边框，内部接缝完全平。</p>
 */
public class AntiCorrosionBlock extends Block {

    public static final BooleanProperty NORTH = BooleanProperty.create("north");
    public static final BooleanProperty EAST = BooleanProperty.create("east");
    public static final BooleanProperty SOUTH = BooleanProperty.create("south");
    public static final BooleanProperty WEST = BooleanProperty.create("west");

    public AntiCorrosionBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(NORTH, false).setValue(EAST, false)
                .setValue(SOUTH, false).setValue(WEST, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST);
    }

    private static boolean same(BlockGetter level, BlockPos pos, Direction dir) {
        return level.getBlockState(pos.relative(dir)).is(ModBlocks.ANTI_CORROSION_BLOCK.get());
    }

    private static BlockState withNeighbors(BlockState state, BlockGetter level, BlockPos pos) {
        return state.setValue(NORTH, same(level, pos, Direction.NORTH))
                .setValue(EAST, same(level, pos, Direction.EAST))
                .setValue(SOUTH, same(level, pos, Direction.SOUTH))
                .setValue(WEST, same(level, pos, Direction.WEST));
    }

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
}
