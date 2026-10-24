package com.deepspacedeployer.mixin;

import com.deepspacedeployer.fluid.CorrosiveFluidLog;
import com.deepspacedeployer.fluid.ModFluids;
import com.deepspacedeployer.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

/**
 * 给<b>所有带 {@code WATERLOGGED} 属性的方块</b>加上"能装腐蚀液"的能力。
 *
 * <p>原理：原版这套逻辑是 {@link SimpleWaterloggedBlock} 的 <b>接口默认方法</b>
 * （{@code canPlaceLiquid} / {@code placeLiquid} / {@code pickupBlock}）。
 * 往 {@link Block} 里加同名同签名的方法后，<b>类里的方法会盖过接口默认方法</b>，
 * 所以一次就能覆盖半砖、楼梯、栅栏、墙、活板门……所有含水方块。</p>
 *
 * <p>兼容性：水的分支按原版逻辑原样复刻，所以原有的"水+半砖"行为不变。</p>
 */
@Mixin(Block.class)
public abstract class BlockFluidMixin {

    /**
     * 能不能把这种液体灌进去（原版默认：只认水）。
     * 这里额外接受腐蚀液。
     */
    public boolean canPlaceLiquid(@Nullable Player player, BlockGetter level, BlockPos pos,
                                  BlockState state, Fluid fluid) {
        if (fluid.isSame(ModFluids.CORROSIVE_STILL.get()) && state.hasProperty(BlockStateProperties.WATERLOGGED)) {
            return !state.getValue(BlockStateProperties.WATERLOGGED);
        }
        return fluid == Fluids.WATER;                    // 原版行为
    }

    /**
     * 灌进去。腐蚀液走我们自己的记录表；水仍按原版写 WATERLOGGED。
     */
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluidState) {
        boolean corrosive = fluidState.getType().isSame(ModFluids.CORROSIVE_STILL.get());
        if (corrosive && state.hasProperty(BlockStateProperties.WATERLOGGED)) {
            if (state.getValue(BlockStateProperties.WATERLOGGED)) {
                return false;
            }
            if (!level.isClientSide()) {
                level.setBlock(pos, state.setValue(BlockStateProperties.WATERLOGGED, Boolean.TRUE), 3);
                if (level instanceof ServerLevel serverLevel) {
                    CorrosiveFluidLog.get(serverLevel).mark(pos);
                    // 含腐蚀溶液的含水方块<b>自己也会被腐蚀</b>（老板 2026-10-24 定）：
                    // 立刻登记成溶蚀候选，计时到了就整块消失（不依赖旁边有没有液体）。
                    com.deepspacedeployer.corrosion.WorldCorrosion.register(serverLevel, pos);
                }
                level.scheduleTick(pos, fluidState.getType(), fluidState.getType().getTickDelay(level));
            }
            return true;
        }
        // ---- 原版水 ----
        if (!state.hasProperty(BlockStateProperties.WATERLOGGED)
                || state.getValue(BlockStateProperties.WATERLOGGED)
                || fluidState.getType() != Fluids.WATER) {
            return false;
        }
        if (!level.isClientSide()) {
            level.setBlock(pos, state.setValue(BlockStateProperties.WATERLOGGED, Boolean.TRUE), 3);
            level.scheduleTick(pos, fluidState.getType(), fluidState.getType().getTickDelay(level));
        }
        return true;
    }

    /**
     * 舀出来。装的是腐蚀液就给腐蚀液桶，否则原版水桶。
     */
    public ItemStack pickupBlock(@Nullable Player player, LevelAccessor level, BlockPos pos, BlockState state) {
        if (!state.hasProperty(BlockStateProperties.WATERLOGGED)
                || !state.getValue(BlockStateProperties.WATERLOGGED)) {
            return ItemStack.EMPTY;
        }
        boolean corrosive = false;
        if (level instanceof ServerLevel serverLevel) {
            CorrosiveFluidLog log = CorrosiveFluidLog.get(serverLevel);
            corrosive = log.contains(pos);
            if (corrosive) {
                log.clear(pos);
            }
        }
        level.setBlock(pos, state.setValue(BlockStateProperties.WATERLOGGED, Boolean.FALSE), 3);
        if (!state.canSurvive(level, pos)) {
            level.destroyBlock(pos, true);
        }
        return corrosive ? new ItemStack(ModItems.CORROSIVE_BUCKET.get()) : new ItemStack(Items.WATER_BUCKET);
    }
}
