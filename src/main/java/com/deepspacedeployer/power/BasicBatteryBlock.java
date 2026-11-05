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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * 基础蓄电池：储能逻辑在 {@link BasicBatteryBlockEntity}，这里管朝向、比较器和主动输出开关。
 *
 * <ul>
 *   <li>比较器：电量 0~15 档</li>
 *   <li>扳手右键：切换<b>主动输出</b>（{@link #OUTPUT}）——开了以后每 tick 主动往相邻
 *       能受电的方块推电，不用等电线来拉</li>
 * </ul>
 */
public class BasicBatteryBlock extends Block implements EntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    /** 主动输出模式：开着就往六邻推电（扳手右键切换）。 */
    public static final BooleanProperty OUTPUT = BooleanProperty.create("output");

    public static final MapCodec<BasicBatteryBlock> CODEC = simpleCodec(BasicBatteryBlock::new);

    public BasicBatteryBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(OUTPUT, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, OUTPUT);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(OUTPUT, false);      // 放下时默认被动，等电线来拉
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;   // 交给 GeckoLib
    }

    /** 扳手右键：切换主动输出（和发动机同一套扳手判定）。 */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!ElectricEngineBlock.isWrench(stack)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            BlockState next = state.setValue(OUTPUT, !state.getValue(OUTPUT));
            // flag 3 = 通知邻居 + 发客户端（比较器/渲染都要跟着变）
            level.setBlock(pos, next, 3);
            if (player instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.translatable(next.getValue(OUTPUT)
                        ? "msg.deepspacedeployer.battery_output_on"
                        : "msg.deepspacedeployer.battery_output_off"), true);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** 比较器：电量 0~15 档，没装护目镜也能估个大概。 */
    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof BasicBatteryBlockEntity battery
                ? battery.analogOutput()
                : 0;
    }

    /** 主动输出要每 tick 推电，所以必须有 ticker。 */
    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                 BlockEntityType<T> type) {
        return (lvl, pos, st, be) -> {
            if (be instanceof BasicBatteryBlockEntity battery) {
                battery.tick();
            }
        };
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BasicBatteryBlockEntity(pos, state);
    }
}
