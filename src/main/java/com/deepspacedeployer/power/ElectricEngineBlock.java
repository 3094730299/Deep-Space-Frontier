package com.deepspacedeployer.power;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;

import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import com.simibubi.create.content.kinetics.base.IRotate;

/**
 * 基础电力发动机：Create 动能方块。
 *
 * <ul>
 *   <li>有方向性：放置时正面朝玩家（{@link #FACING}）</li>
 *   <li>传动轴只从<b>背面</b>（{@code FACING.getOpposite()}）输出</li>
 *   <li>电力只从<b>左邻面</b>（{@code FACING.getClockWise()}）输入</li>
 *   <li>扳手点<b>顶面</b>：右键 +1 RPM、潜行右键 −1 RPM（0 ~ 256）</li>
 * </ul>
 */
public class ElectricEngineBlock extends Block implements EntityBlock, IRotate {

    /** 碰撞/选区体积：顶部比整格低 2 像素（14/16） */
    private static final VoxelShape ENGINE_SHAPE =
            Shapes.box(0.0D, 0.0D, 0.0D, 1.0D, 14.0D / 16.0D, 1.0D);

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final MapCodec<ElectricEngineBlock> CODEC = simpleCodec(ElectricEngineBlock::new);

    public ElectricEngineBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    /** 正面朝玩家 */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    /** 传动轴只从背面出 */
    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face == state.getValue(FACING).getOpposite();
    }

    /** 轴 = 正/背面那条水平轴 */
    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(FACING).getAxis();
    }

    /** 电力面：正面左边（玩家视角） */
    public static Direction energyFace(BlockState state) {
        return state.getValue(FACING).getClockWise();
    }

    /** 拿扳手右键顶面 → 调转速 */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!isWrench(stack)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && player instanceof ServerPlayer sp
                && level.getBlockEntity(pos) instanceof ElectricEngineBlockEntity engine) {
            if (player.isShiftKeyDown() && hit.getDirection() == Direction.UP) {
                // 潜行 + 顶面：调转速（每次 ±1）
                engine.setSpeed(engine.speed() + 1);
                sp.displayClientMessage(Component.translatable(
                        "msg.deepspacedeployer.engine_speed", engine.speed()), true);
            } else {
                // 普通扳手右键：反转旋转方向
                engine.toggleReversed();
                sp.displayClientMessage(Component.translatable(
                        "msg.deepspacedeployer.engine_direction",
                        Component.translatable(engine.isReversed()
                                ? "msg.deepspacedeployer.engine_reversed"
                                : "msg.deepspacedeployer.engine_normal")), true);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }



    /** 扳手判定：注册名里带 wrench 的物品都算（Create 扳手 / 其他扳手） */
    public static boolean isWrench(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        var key = stack.getItem().builtInRegistryHolder().key().location();
        return key.getPath().contains("wrench");
    }

    /** 世界里的模型由 GeckoLib 渲染器画，方块本体不画 */
    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    /** 必须有 ticker：耗电 / 通电判定都在方块实体的 tick() 里 */
    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                 BlockEntityType<T> type) {
        return (lvl, pos, st, be) -> {
            if (be instanceof ElectricEngineBlockEntity engine) {
                engine.tick();
            }
        };
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos,
                                  CollisionContext context) {
        return ENGINE_SHAPE;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ElectricEngineBlockEntity(pos, state);
    }
}
