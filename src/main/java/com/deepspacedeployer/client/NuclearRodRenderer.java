package com.deepspacedeployer.client;

import com.deepspacedeployer.nuclear.NuclearRodBlockEntity;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

public class NuclearRodRenderer extends GeoBlockRenderer<NuclearRodBlockEntity> {

    public NuclearRodRenderer() {
        super(new NuclearRodGeoModel());
    }
}
