package com.deepspacedeployer.world;

import com.deepspacedeployer.DeepSpaceDeployer;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;

/**
 * 群系的资源键（<b>故意不引用 TerraBlender</b>）。
 *
 * <p>这样即使没装 TerraBlender、{@link CorrosionRegion} 那个类加载不了，
 * 别的地方（比如"在腐蚀群系里给状态效果"）也能安全地用这个 key。</p>
 */
public final class ModBiomes {

    public static final ResourceKey<Biome> CORROSION_WASTES = ResourceKey.create(
            Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "corrosion_wastes"));

    private ModBiomes() {
    }
}
