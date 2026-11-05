package com.deepspacedeployer.nuclear;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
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
 * 核料棒堆：放在地上显示 1~16 根的建模。
 *
 * <ul>
 *   <li>放置时按手上堆叠数量决定根数（消耗对应数量）</li>
 *   <li>空手右键：取回 1 根；潜行 + 右键：全部取回</li>
 *   <li>打掉整堆：掉出 {@code count} 根核料棒（掉落表是空的，掉落由 {@link #playerDestroy} 负责）</li>
 *   <li>模型由 GeckoLib 渲染：只用一份满模型，按 {@link #COUNT} 显隐 {@code rodN} 骨骼
 *       （见客户端 NuclearRodRenderer；别改成每个根数一份 geo）</li>
 * </ul>
 */
public class NuclearRodBlock extends Block implements EntityBlock {

    public static final int MAX_COUNT = 16;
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

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        int count = state.getValue(COUNT);
        boolean all = player.isShiftKeyDown();
        int taken = all ? count : 1;
        if (!level.isClientSide) {
            ItemStack stack = new ItemStack(
                    com.deepspacedeployer.registry.ModItems.NUCLEAR_ROD.get(), taken);
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false);
            }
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
        Block.popResource(level, pos, new ItemStack(
                com.deepspacedeployer.registry.ModItems.NUCLEAR_ROD.get(), count));
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new NuclearRodBlockEntity(pos, state);
    }
}
