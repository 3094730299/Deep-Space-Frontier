package com.deepspacedeployer.client;

import com.deepspacedeployer.power.BasicBatteryBlockEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.DefaultedBlockGeoModel;

public class BasicBatteryGeoModel extends DefaultedBlockGeoModel<BasicBatteryBlockEntity> {

    public BasicBatteryGeoModel() {
        super(ResourceLocation.fromNamespaceAndPath("deepspacedeployer", "basic_battery"));
    }

    @Override
    public ResourceLocation getTextureResource(BasicBatteryBlockEntity animatable) {
        return ResourceLocation.fromNamespaceAndPath("deepspacedeployer", "textures/block/basic_battery.png");
    }
}
