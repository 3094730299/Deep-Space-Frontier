package com.deepspacedeployer.mixin;

import com.deepspacedeployer.fluid.CorrosiveFluid;
import com.deepspacedeployer.fluid.CorrosiveFluidLog;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 让"含水的不完整方块"可以装<b>腐蚀液</b>而不是水。
 *
 * <p>原版 {@code Level#getFluidState(BlockPos)} 从区块里读流体；含水方块里恒为水。
 * 这里在 HEAD 处判断：</p>
 * <ul>
 *   <li><b>服务端</b>：查 {@link CorrosiveFluidLog}（真值，随存档持久化）；</li>
 *   <li><b>客户端</b>：没有同步，用"这一格含水 + 周围 6 格有腐蚀液"近似（腐蚀池里足够准）。</li>
 * </ul>
 *
 * <p>{@code require = 0}：万一 Sable/别的模组改了方法签名，这里注入失败也不会崩启动，
 * 只是退回原先"含水=水"的行为。</p>
 */
@Mixin(Level.class)
public abstract class LevelFluidMixin {

    @Inject(method = "getFluidState", at = @At("HEAD"), cancellable = true, require = 0)
    private void dsd$corrosiveWaterlogged(BlockPos pos, CallbackInfoReturnable<FluidState> cir) {
        Level level = (Level) (Object) this;
        BlockState state = level.getBlockState(pos);
        if (!state.hasProperty(BlockStateProperties.WATERLOGGED) || !state.getValue(BlockStateProperties.WATERLOGGED)) {
            return;
        }
        if (level instanceof ServerLevel serverLevel) {
            CorrosiveFluidLog log = CorrosiveFluidLog.get(serverLevel);
            if (log.contains(pos)) {
                cir.setReturnValue(CorrosiveFluid.sourceState());
                return;
            }
            // 记录过期（方块被换掉了）：顺手清掉，避免无限增长
            if (!log.contains(pos) && CorrosiveFluid.hasCorrosiveNeighbor(level, pos)) {
                cir.setReturnValue(CorrosiveFluid.sourceState());
            }
            return;
        }
        // 客户端：没有同步数据，只能猜。要求"被腐蚀液包住"（6 面里至少 4 面），
        // 这样池子边上的普通含水方块不会被误画成腐蚀液。
        if (CorrosiveFluid.enclosedBy(level, pos, 4)) {
            cir.setReturnValue(CorrosiveFluid.sourceState());
        }
    }
}
