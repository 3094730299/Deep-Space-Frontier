package com.deepspacedeployer.harvester;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import org.jetbrains.annotations.Nullable;
import com.simibubi.create.content.kinetics.base.IRotate;

/** 酸蚀采集器：6 向方块，FACING 面吃 Create 应力，两侧出物品。 */
public class AcidHarvesterBlock extends Block implements EntityBlock, IRotate {

    /** 6 向（含上/下）：放置用的是 {@code getNearestLookingDirection()}，所以这里必须是 6 值属性，
     *  用 {@code HorizontalDirectionalBlock.FACING}（4 值）会在抬头/低头摆放时炸。 */
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final MapCodec<AcidHarvesterBlock> CODEC = simpleCodec(AcidHarvesterBlock::new);

    public AcidHarvesterBlock(Properties properties) {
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

    /** 放置时朝向玩家（输入面对玩家） */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getNearestLookingDirection());
    }

    /** 只有 FACING 面能连传动杆 */
    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return state.getValue(FACING) == face;
    }

    /** 传动轴围绕 FACING 的轴转动 */
    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(FACING).getAxis();
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AcidHarvesterBlockEntity(pos, state);
    }
}
