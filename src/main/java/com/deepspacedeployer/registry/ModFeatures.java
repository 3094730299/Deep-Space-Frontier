package com.deepspacedeployer.registry;

import com.deepspacedeployer.DeepSpaceDeployer;
import com.deepspacedeployer.world.SulfurCrystalFeature;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 地物注册。
 *
 * <p>{@code sulfur_crystal_cluster}：腐蚀群系地下的硫磺水晶菱形晶簇。</p>
 */
public final class ModFeatures {

    public static final DeferredRegister<Feature<?>> FEATURES =
            DeferredRegister.create(Registries.FEATURE, DeepSpaceDeployer.MOD_ID);

    public static final DeferredHolder<Feature<?>, SulfurCrystalFeature> SULFUR_CRYSTAL_CLUSTER =
            FEATURES.register("sulfur_crystal_cluster", SulfurCrystalFeature::new);

    public static void register(IEventBus modEventBus) {
        FEATURES.register(modEventBus);
    }

    private ModFeatures() {
    }
}
