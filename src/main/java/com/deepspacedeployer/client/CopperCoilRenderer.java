package com.deepspacedeployer.client;

import com.deepspacedeployer.power.CopperCoilBlockEntity;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/**
 * 铜线圈（方块形态）渲染器：静止模型，朝向完全交给 GeckoLib 的 {@code rotateBlock}。
 */
public class CopperCoilRenderer extends GeoBlockRenderer<CopperCoilBlockEntity> {

    public CopperCoilRenderer() {
        super(new CopperCoilGeoModel());
    }
}
