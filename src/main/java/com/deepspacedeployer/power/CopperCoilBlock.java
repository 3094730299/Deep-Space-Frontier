package com.deepspacedeployer.power;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;

/**
 * 铜线圈（方块形态）：发电机上那个转子的"零件"，也可以单独摆在地上当部件/装饰。
 *
 * <ul>
 *   <li>模型是美术导出的 {@code geo/block/copper_coil.geo.json}（单骨骼 {@code 传动杆}，
 *       64×64 贴图），尺寸 x ±6、y 0~12、z ±8 —— 正好塞进一格</li>
 *   <li>{@code FACING} = 转子的轴向（和发电机同一个套路：放的时候"背面朝玩家"，
 *       所以和同一方向放的发电机轴向一致）</li>
 *   <li>扳手右键：原地转 90°（只影响朝向）；扳手 + 潜行：拆回物品</li>
 *   <li>拿在手上右键发电机 → 装到发电机上（见 {@link GeneratorBlock#useItemOn}）</li>
 * </ul>
 */
public class CopperCoilBlock extends Block implements net.minecraft.world.level.block.EntityBlock,
        IWrenchable {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final MapCodec<CopperCoilBlock> CODEC = simpleCodec(CopperCoilBlock::new);

    /** 碰撞/选区：模型实际占的体积（x 2~14、y 0~12、z 满格） */
    private static final VoxelShape SHAPE =
            Shapes.box(2.0D / 16.0D, 0.0D, 0.0D, 14.0D / 16.0D, 12.0D / 16.0D, 1.0D);

    public CopperCoilBlock(Properties properties) {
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

    /** 和发电机同一套：背面朝玩家，两个的轴向自然对齐。 */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    /** 世界里的模型由 GeckoLib 渲染器画，方块本体不画 */
    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos,
                                  CollisionContext context) {
        return SHAPE;
    }

    /** 扳手右键：原地转 90°（线圈是对称的，转起来只影响朝向观感）。 */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        BlockState rotated = state.setValue(FACING, state.getValue(FACING).getClockWise());
        level.setBlock(context.getClickedPos(), rotated, 3);
        level.playSound(null, context.getClickedPos(), state.getSoundType().getPlaceSound(),
                SoundSource.BLOCKS, 0.6F, 1.3F);
        IWrenchable.playRotateSound(level, context.getClickedPos());
        return InteractionResult.SUCCESS;
    }

    // ---------------- 结构旋转 ----------------

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    // ---------------- 方块实体（只为 GeckoLib 渲染） ----------------

    @Nullable
    @Override
    public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(
            BlockPos pos, BlockState state) {
        return new CopperCoilBlockEntity(pos, state);
    }
}
