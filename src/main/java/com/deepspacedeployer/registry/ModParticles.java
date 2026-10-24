package com.deepspacedeployer.registry;

import com.deepspacedeployer.DeepSpaceDeployer;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 粒子注册。
 *
 * <p>{@code corrosive_bubble}：腐蚀液冒上来的气泡（上升 + 末尾胀大崩裂）。</p>
 */
public final class ModParticles {

    public static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, DeepSpaceDeployer.MOD_ID);

    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> CORROSIVE_BUBBLE =
            PARTICLES.register("corrosive_bubble", () -> new SimpleParticleType(false));

    public static void register(IEventBus modEventBus) {
        PARTICLES.register(modEventBus);
    }

    private ModParticles() {
    }
}
