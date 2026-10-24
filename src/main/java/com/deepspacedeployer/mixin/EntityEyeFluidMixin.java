package com.deepspacedeployer.mixin;

import com.deepspacedeployer.fluid.ModFluids;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.tags.TagKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 让「眼睛泡在腐蚀液里」在<b>光影（Iris）</b>看来等同于「眼睛在水里」。
 *
 * <h2>为什么需要这个</h2>
 * <p>我们的水下可见度是靠 {@code IClientFluidTypeExtensions#modifyFogRender}（改
 * {@code RenderSystem} 的雾距离）实现的，但 <b>Iris 光影会整个接管雾</b>，
 * 那套值直接被忽略。光影判断"要不要加水的雾"看的是
 * {@code Entity#isEyeInFluid(FluidTags.WATER)} / {@code isEyeInWater}，
 * 而我们的流体不属于水标签 → 光影认为人在空气里 → <b>一点雾都不加，能看极远</b>。</p>
 *
 * <p>所以这里只在 <b>眼睛确实泡在腐蚀液里</b> 时，对 {@code FluidTags.WATER} 的询问回答"是"。
 * 效果：光影会套用它自己的"水下雾"，液体里终于不清晰了。</p>
 *
 * <p><b>注意</b>：光影下的雾距离由光影包自己决定（Complementary / Photon 都有水下雾选项），
 * 我们只能让它"算作在水里"，没法强制成 24 格；想更浓就在光影设置里调水下雾。</p>
 *
 * <p>{@code require = 0}：万一别家模组改了这个方法签名，注入失败只记日志、不崩启动。</p>
 */
@Mixin(Entity.class)
public abstract class EntityEyeFluidMixin {

    @Inject(method = "isEyeInFluid", at = @At("HEAD"), cancellable = true, require = 0)
    private void dsd$corrosiveEyeCountsAsWater(TagKey<Fluid> tag, CallbackInfoReturnable<Boolean> cir) {
        if (tag != FluidTags.WATER) {
            return;
        }
        Entity self = (Entity) (Object) this;
        if (self.getEyeInFluidType() == ModFluids.CORROSIVE_TYPE.get()) {
            cir.setReturnValue(Boolean.TRUE);
        }
    }
}
