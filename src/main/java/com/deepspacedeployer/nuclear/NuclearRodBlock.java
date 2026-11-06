package com.deepspacedeployer.nuclear;

import com.deepspacedeployer.registry.ModItems;
import com.deepspacedeployer.util.PlayerStash;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * 核料棒堆：放在地上显示 1~20 根的建模。
 *
 * <ul>
 *   <li>放置时按手上堆叠数量决定根数（消耗对应数量）</li>
 *   <li><b>手持核料棒右键</b>：往这一堆里再插几根（插到 {@link #MAX_COUNT} 为止）——
 *       物品最多只能堆 16，插满 20 根只能靠这个</li>
 *   <li>空手右键：取回 1 根；潜行 + 右键：全部取回（背包满了吐脚下）</li>
 *   <li>打掉整堆：掉出 {@code count} 根核料棒（掉落表是空的，掉落由 {@link #playerDestroy} 负责）</li>
 *   <li>模型由 GeckoLib 渲染：只用一份满模型，按 {@link #COUNT} 显隐 {@code rod1..rodN} 骨骼
 *       （见客户端 NuclearRodRenderer；别改成每个根数一份 geo）</li>
 * </ul>
 */
public class NuclearRodBlock extends Block implements EntityBlock {

    /** 一堆最多 20 根（美术的新 geo 是 {@code rod1}~{@code rod20}，1 基） */
    public static final int MAX_COUNT = 20;
    public static final IntegerProperty COUNT = IntegerProperty.create("count", 1, MAX_COUNT);
    public static final MapCodec<NuclearRodBlock> CODEC = simpleCodec(NuclearRodBlock::new);

    public NuclearRodBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(COUNT, 1));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(COUNT);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;   // 交给 GeckoLib 渲染
    }

    /**
     * 手持核料棒右键：往这一堆里再插几根。
     *
     * <p>插不下（已经 20 根）就 {@code PASS_TO_DEFAULT_BLOCK_INTERACTION}，让物品自己的
     * {@code place} 去旁边另起一堆。</p>
     */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                               Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(ModItems.NUCLEAR_ROD.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        int count = state.getValue(COUNT);
        if (count >= MAX_COUNT) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        int adding = Math.min(stack.getCount(), MAX_COUNT - count);
        if (!level.isClientSide && adding > 0) {
            level.setBlock(pos, state.setValue(COUNT, count + adding), 3);
            stack.shrink(adding);
            level.playSound(null, pos, state.getSoundType().getPlaceSound(),
                    SoundSource.BLOCKS, 1.0F, 1.0F);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** 空手右键：取回 1 根 / 潜行取回全部（背包满了吐脚下）。 */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        int count = state.getValue(COUNT);
        boolean all = player.isShiftKeyDown();
        int taken = all ? count : 1;
        if (!level.isClientSide) {
            PlayerStash.give(player, new ItemStack(ModItems.NUCLEAR_ROD.get(), taken));
            if (taken >= count) {
                level.removeBlock(pos, false);
            } else {
                level.setBlock(pos, state.setValue(COUNT, count - taken), 3);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /**
     * 挖掉整堆 → 掉出等量的核料棒。
     *
     * <p>掉落表 {@code loot_table/blocks/nuclear_rod.json} 是空的（原版掉落表没法把方块状态里的
     * 根数变成掉落数量），所以数量在这里补。</p>
     */
    @Override
    public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state,
                              @Nullable BlockEntity blockEntity, ItemStack tool) {
        super.playerDestroy(level, player, pos, state, blockEntity, tool);   // 统计 / 疲劳值，掉落表空的
        if (level.isClientSide || player.isCreative()) {
            return;
        }
        int count = state.getValue(COUNT);
        if (count <= 0) {
            return;
        }
        Block.popResource(level, pos, new ItemStack(ModItems.NUCLEAR_ROD.get(), count));
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new NuclearRodBlockEntity(pos, state);
    }
}
