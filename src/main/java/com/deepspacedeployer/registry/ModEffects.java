package com.deepspacedeployer.registry;

import com.deepspacedeployer.DeepSpaceDeployer;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 状态效果注册。
 *
 * <p>{@code acid_erosion}：酸蚀（泡进腐蚀液获得，持续 1 分钟，牛奶洗不掉）。</p>
 */
public final class ModEffects {

    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(Registries.MOB_EFFECT, DeepSpaceDeployer.MOD_ID);

    public static final DeferredHolder<MobEffect, com.deepspacedeployer.effect.AcidErosionEffect> ACID_EROSION =
            EFFECTS.register("acid_erosion", com.deepspacedeployer.effect.AcidErosionEffect::new);

    public static void register(IEventBus modEventBus) {
        EFFECTS.register(modEventBus);
    }

    private ModEffects() {
    }
}
