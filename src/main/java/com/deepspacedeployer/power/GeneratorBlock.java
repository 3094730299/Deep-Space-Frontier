package com.deepspacedeployer.power;

import com.deepspacedeployer.item.GeneratorItem;
import com.deepspacedeployer.registry.ModBlockEntities;
import com.deepspacedeployer.registry.ModItems;
import com.deepspacedeployer.util.PlayerStash;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * 基础发电机（动能 → FE）。
 *
 * <ul>
 *   <li>水平朝向 {@code FACING}：<b>正、背两面都接传动轴</b>（同一根轴，可以串在轴线上，
 *       本质就是个传动杆）</li>
 *   <li>电力从除轴面以外的四面输出（左右 + 上下），并且每 tick 主动往邻居推电</li>
 *   <li><b>手持铜线圈右键</b>：播"装"动画 → 装上（之后才接应力、才发电）</li>
 *   <li><b>扳手右键（不潜行）</b>：播"拆"动画 → 铜线圈进背包</li>
 *   <li><b>扳手 + 潜行右键</b>：整台拆成一个物品（线圈状态 / 电量都带走）</li>
 *   <li>镐子挖掉：掉一个带着线圈状态和电量的发电机物品（掉落表是空的，由
 *       {@link #playerDestroy} 负责）</li>
 * </ul>
 *
 * <p>⚠️ 应力 / 发电 / 动画全在 {@link GeneratorBlockEntity} 里，这里只管交互。
 * 渲染走 GeckoLib（方块和物品都用同一个模型，物品由 {@link GeneratorItem} 的 BEWLR 画）。</p>
 *
 * <p>⚠️⚠️ <b>潜行 + 扳手必须走 {@link IWrenchable#onSneakWrenched}</b>：原版
 * {@code ServerPlayerGameMode.useItemOn} 里有一句
 * {@code boolean flag1 = player.isSecondaryUseActive() && 手上非空;}，
 * 「潜行 + 手上有东西」时<b>根本不会调用方块自己的 {@code useItemOn}</b>，
 * 而是直接交给物品的 {@code useOn} —— 也就是 Create 扳手。所以这里光在 {@code useItemOn}
 * 里判断 {@code isShiftKeyDown()} 是永远进不去的，必须实现 {@code onSneakWrenched}；
 * 否则会落到 IWrenchable 的默认实现（{@code Block.getDrops} + 清方块），
 * 而我们的掉落表是空的 → <b>拆了直接消失</b>（老板 2026-11-07 实测踩到的就是这个）。</p>
 */
public class GeneratorBlock extends HorizontalKineticBlock implements IBE<GeneratorBlockEntity> {

    public GeneratorBlock(Properties properties) {
        super(properties);
    }

    /** 传动轴 = 正/背面那条水平轴 */
    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(HORIZONTAL_FACING).getAxis();
    }

    /**
     * <b>前后两面都接传动轴</b>（老板 2026-11-06：本质就是个传动杆，要能串在轴线上）。
     *
     * <p>所以只有和 {@code FACING} 同轴的两面（正面 / 背面）是轴的进出口，
     * 剩下四面（左右 + 上下）都是电力输出面 —— 见
     * {@link GeneratorBlockEntity#exposesEnergyTo}。</p>
     */
    @Override
    public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction face) {
        return face.getAxis() == state.getValue(HORIZONTAL_FACING).getAxis();
    }

    /** 世界里的模型由 GeckoLib 渲染器画，方块本体不画 */
    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    // ---------------- 不潜行时的右键（原版会调到这里） ----------------

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                               Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof GeneratorBlockEntity generator)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        boolean wrench = ElectricEngineBlock.isWrench(stack);
        boolean coilItem = stack.is(ModItems.COPPER_COIL.get());
        if (!wrench && !coilItem) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (generator.isAnimationLocked()) {
            if (!level.isClientSide) {
                actionBar(player, "msg.deepspacedeployer.generator_locked");
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        if (coilItem) {
            installCoil(level, pos, state, generator, player, stack);
        } else if (generator.isCoilInstalled()) {
            removeCoil(level, pos, state, generator, player);
        } else {
            actionBar(player, "msg.deepspacedeployer.generator_no_coil");
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    // ---------------- 扳手（潜行 / 不潜行都会经过这里） ----------------

    /**
     * 扳手 + 潜行右键：整台拆成一个物品。
     *
     * <p>这条路是「潜行时原版跳过方块 useItemOn」的唯一入口，见类注释。</p>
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
        BlockPos pos = context.getClickedPos();
        if (!(level.getBlockEntity(pos) instanceof GeneratorBlockEntity generator)) {
            return InteractionResult.PASS;
        }
        if (generator.isAnimationLocked()) {
            actionBar(player, "msg.deepspacedeployer.generator_locked");
            return InteractionResult.SUCCESS;
        }
        dismantle(level, pos, state, generator, player);
        return InteractionResult.SUCCESS;
    }

    /**
     * 扳手右键（不潜行）：拆线圈。
     *
     * <p>正常情况下 {@link #useItemOn} 已经吃掉了，这里是兜底 —— 万一哪天
     * {@code useItemOn} 没被调用（比如别的模组也插手了右键），照样是拆线圈而不是被转个方向。</p>
     */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Player player = context.getPlayer();
        Level level = context.getLevel();
        if (player == null) {
            return InteractionResult.PASS;
        }
        if (!(level instanceof net.minecraft.server.level.ServerLevel)) {
            return InteractionResult.SUCCESS;
        }
        BlockPos pos = context.getClickedPos();
        if (!(level.getBlockEntity(pos) instanceof GeneratorBlockEntity generator)) {
            return InteractionResult.PASS;
        }
        if (generator.isAnimationLocked()) {
            actionBar(player, "msg.deepspacedeployer.generator_locked");
            return InteractionResult.SUCCESS;
        }
        if (generator.isCoilInstalled()) {
            removeCoil(level, pos, state, generator, player);
        } else {
            actionBar(player, "msg.deepspacedeployer.generator_no_coil");
        }
        return InteractionResult.SUCCESS;
    }

    // ---------------- 三个动作 ----------------

    /** 装线圈：播"装"动画 + 扣 1 个。 */
    private void installCoil(Level level, BlockPos pos, BlockState state,
                             GeneratorBlockEntity generator, Player player, ItemStack stack) {
        if (generator.isCoilInstalled()) {
            actionBar(player, "msg.deepspacedeployer.generator_has_coil");
            return;
        }
        generator.startCoilAnimation(true);
        if (!player.isCreative()) {
            stack.shrink(1);
        }
        level.playSound(null, pos, state.getSoundType().getPlaceSound(),
                SoundSource.BLOCKS, 0.8F, 1.4F);
        actionBar(player, "msg.deepspacedeployer.generator_coil_install");
    }

    /** 拆线圈：播"拆"动画 + 线圈进背包（方块留在原地，动画播完才算真拆掉）。 */
    private void removeCoil(Level level, BlockPos pos, BlockState state,
                            GeneratorBlockEntity generator, Player player) {
        generator.startCoilAnimation(false);
        PlayerStash.give(player, new ItemStack(ModItems.COPPER_COIL.get()));   // 满了吐脚下
        level.playSound(null, pos, state.getSoundType().getBreakSound(),
                SoundSource.BLOCKS, 0.6F, 1.6F);
        actionBar(player, "msg.deepspacedeployer.generator_coil_remove");
    }

    /** 整台拆成一个物品（线圈状态 + 电量都带走）。 */
    private void dismantle(Level level, BlockPos pos, BlockState state,
                           GeneratorBlockEntity generator, Player player) {
        if (!player.isCreative()) {
            PlayerStash.give(player, GeneratorItem.withState(
                    new ItemStack(ModItems.GENERATOR.get()),
                    generator.effectiveCoil(),     // 动画中拆掉时按"动画结束后的状态"算，免得线圈刷两份
                    generator.energy()));
        }
        level.removeBlock(pos, false);
        level.playSound(null, pos, state.getSoundType().getBreakSound(),
                SoundSource.BLOCKS, 0.7F, 1.0F);
    }

    /**
     * 镐子挖掉：掉一个"带着线圈状态 + 电量"的发电机物品。
     *
     * <p>掉落表 {@code loot_table/blocks/generator.json} 是空的（原版掉落表拿不到方块实体里的状态），
     * 内容在这里给。</p>
     */
    @Override
    public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state,
                              @Nullable BlockEntity blockEntity, ItemStack tool) {
        super.playerDestroy(level, player, pos, state, blockEntity, tool);   // 统计 / 疲劳值
        if (level.isClientSide || player.isCreative()) {
            return;
        }
        boolean coil = blockEntity instanceof GeneratorBlockEntity generator && generator.effectiveCoil();
        int energy = blockEntity instanceof GeneratorBlockEntity generator ? generator.energy() : 0;
        popResource(level, pos, GeneratorItem.withState(
                new ItemStack(ModItems.GENERATOR.get()), coil, energy));
    }

    private static void actionBar(Player player, String key) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.displayClientMessage(Component.translatable(key), true);
        }
    }

    // ---------------- 方块实体 ----------------

    @Override
    public Class<GeneratorBlockEntity> getBlockEntityClass() {
        return GeneratorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends GeneratorBlockEntity> getBlockEntityType() {
        return ModBlockEntities.GENERATOR.get();
    }
}
