package com.deepspacedeployer.client;

import com.deepspacedeployer.power.BasicBatteryBlockEntity;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

public class BasicBatteryRenderer extends GeoBlockRenderer<BasicBatteryBlockEntity> {

    public BasicBatteryRenderer() {
        super(new BasicBatteryGeoModel());
    }
}
