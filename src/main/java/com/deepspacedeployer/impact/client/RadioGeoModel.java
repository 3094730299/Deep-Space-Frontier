package com.deepspacedeployer.impact.client;

import com.deepspacedeployer.impact.ImpactDrillModule;
import com.deepspacedeployer.impact.RadioBlockEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.DefaultedBlockGeoModel;

/** 电台的 GeckoLib 模型（新导出的 电台.geo.json）。 */
public class RadioGeoModel extends DefaultedBlockGeoModel<RadioBlockEntity> {

    public RadioGeoModel() {
        super(ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID, "radio_terminal"));
    }

    @Override
    public ResourceLocation getTextureResource(RadioBlockEntity animatable) {
        return ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID,
                "textures/block/radio_terminal.png");
    }
}
