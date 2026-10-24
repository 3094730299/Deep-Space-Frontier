package com.deepspacedeployer.world;

import com.deepspacedeployer.DeepSpaceDeployer;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import terrablender.api.Region;
import terrablender.api.RegionType;

import java.util.function.Consumer;

/**
 * 腐蚀荒原（corrosion_wastes）的群系注入：用 TerraBlender 塞进主世界。
 *
 * <p>气候参数挑的是<b>炎热 + 干燥</b>的地表：主世界里沙漠/恶地那一带，
 * 这样玩家能靠"热、干"找到它。</p>
 *
 * <p>⚠️ 这个类直接引用 TerraBlender 的类，所以只能在确认装了 TerraBlender 之后
 * 才允许被加载（见 {@link CorrosionRegionHook}）。没装的世界不会走到这里。</p>
 */
public class CorrosionRegion extends Region {

    public static final ResourceKey<Biome> CORROSION_WASTES = ModBiomes.CORROSION_WASTES;

    public CorrosionRegion() {
        super(ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "corrosion_wastes"),
                RegionType.OVERWORLD, 4);
    }

    @Override
    public void addBiomes(Registry<Biome> registry,
                          Consumer<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> mapper) {
        addBiome(mapper,
                // temperature 热
                Climate.Parameter.span(0.55F, 1.4F),
                // humidity 干
                Climate.Parameter.span(-1.0F, -0.35F),
                // continentalness：放到"海岸/浅海"这一段（低地）→ 陆地稀少，大片是低洼
                Climate.Parameter.span(-0.455F, -0.19F),
                // erosion：偏平坦，少高山
                Climate.Parameter.span(-0.3F, 0.7F),
                // depth 地表
                Climate.Parameter.span(0.2F, 0.9F),
                // weirdness
                Climate.Parameter.span(-1.0F, 1.0F),
                0.0F,
                CORROSION_WASTES);
    }
}
