package com.deepspacedeployer.client;

import com.deepspacedeployer.DeepSpaceDeployer;
import com.deepspacedeployer.power.GeneratorBlockEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.DefaultedBlockGeoModel;

/**
 * 基础发电机的 GeckoLib 模型。
 *
 * <p>模型名是 {@code generator}（不能带 {@code geo/block/} 前缀，会拼成
 * {@code geo/block/geo/block/...} 崩掉）：</p>
 * <ul>
 *   <li>{@code geo/block/generator.geo.json}（美术导出，骨骼：传动杆 / 框架 / 拆卸杆 / 电线 / 1 / 2 / 3）</li>
 *   <li>{@code animations/block/generator.animation.json}（装 / 拆 + 已装 / 未装 两段静止姿势）</li>
 *   <li>{@code textures/block/generator.png}（128×128）</li>
 * </ul>
 */
public class GeneratorGeoModel extends DefaultedBlockGeoModel<GeneratorBlockEntity> {

    public GeneratorGeoModel() {
        super(ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "generator"));
    }

    @Override
    public ResourceLocation getTextureResource(GeneratorBlockEntity animatable) {
        return ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID,
                "textures/block/generator.png");
    }
}
