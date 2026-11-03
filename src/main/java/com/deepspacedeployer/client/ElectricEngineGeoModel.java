package com.deepspacedeployer.client;

import com.deepspacedeployer.DeepSpaceDeployer;
import com.deepspacedeployer.power.ElectricEngineBlockEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.DefaultedBlockGeoModel;

/** 基础电力发动机的 GeckoLib 模型（geo 由 tools/_bbmodel_to_geo_engine.py 从 bbmodel 转出）。 */
public class ElectricEngineGeoModel extends DefaultedBlockGeoModel<ElectricEngineBlockEntity> {

    public ElectricEngineGeoModel() {
        super(ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "electric_engine"));
    }

    @Override
    public ResourceLocation getTextureResource(ElectricEngineBlockEntity animatable) {
        return ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID,
                "textures/block/electric_engine.png");
    }
}
