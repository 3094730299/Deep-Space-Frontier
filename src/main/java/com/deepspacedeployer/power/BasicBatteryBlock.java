package com.deepspacedeployer.power;

import com.deepspacedeployer.item.BasicBatteryItem;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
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
 *   <li>镐子挖掉 / 扳手 + 潜行右键拆进背包：<b>电量跟着物品走</b>（数据组件 {@code battery_energy}）</li>
 *   <li>扳手右键（不潜行）：切换<b>主动输出</b>（{@link #OUTPUT}）——开了以后每 tick 主动往相邻
 *       能受电的方块推电，不用等电线来拉</li>
 * </ul>
 */
public class BasicBatteryBlock extends Block implements EntityBlock, IWrenchable {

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

    /** 扳手右键（不潜行）：切换主动输出。 */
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

    /**
     * 扳手 + 潜行右键：整台拆进背包，电量带走（背包满了就掉在脚下）。
     *
     * <p>⚠️ 必须走 Create 的 {@link IWrenchable#onSneakWrenched}：<b>潜行 + 手上有东西</b>时原版
     * {@code ServerPlayerGameMode.useItemOn} 会跳过方块自己的 {@code useItemOn}，直接交给物品的
     * {@code useOn}（也就是扳手）。以前这段逻辑写在 {@code useItemOn} 里，永远进不去 ——
     * 扳手潜行右键只会落到 IWrenchable 默认实现，而我们的掉落表是空的 → 拆了直接消失。</p>
     */
    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        Player player = context.getPlayer();
        Level level = context.getLevel();
        if (player == null) {
            return InteractionResult.PASS;
        }
        if (!(level instanceof net.minecraft.server.level.ServerLevel)) {
            return InteractionResult.SUCCESS;      // 客户端只做预测
        }
        dismantle(level, context.getClickedPos(), state, player);
        return InteractionResult.SUCCESS;
    }

    /** 扳手 + 潜行：整台拆进背包，电量带走（背包满了就掉在脚下）。 */
    private void dismantle(Level level, BlockPos pos, BlockState state, Player player) {
        int energy = level.getBlockEntity(pos) instanceof BasicBatteryBlockEntity battery
                ? battery.energy()
                : 0;
        ItemStack drop = BasicBatteryItem.withEnergy(
                new ItemStack(com.deepspacedeployer.registry.ModItems.BASIC_BATTERY.get()), energy);
        com.deepspacedeployer.util.PlayerStash.give(player, drop);   // 塞背包，满了吐脚下
        level.removeBlock(pos, false);
        level.playSound(null, pos, state.getSoundType().getBreakSound(),
                net.minecraft.sounds.SoundSource.BLOCKS, 0.7F, 1.0F);
    }

    /**
     * 镐子挖掉：掉一个"带着电量"的蓄电池物品。
     *
     * <p>掉落表现在是空的（原版掉落表拿不到方块实体里的电量），数量/内容在这里给。</p>
     */
    @Override
    public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state,
                              @Nullable BlockEntity blockEntity, ItemStack tool) {
        super.playerDestroy(level, player, pos, state, blockEntity, tool);   // 统计 / 疲劳值
        if (level.isClientSide || player.isCreative()) {
            return;
        }
        int energy = blockEntity instanceof BasicBatteryBlockEntity battery ? battery.energy() : 0;
        popResource(level, pos, BasicBatteryItem.withEnergy(
                new ItemStack(com.deepspacedeployer.registry.ModItems.BASIC_BATTERY.get()), energy));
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
