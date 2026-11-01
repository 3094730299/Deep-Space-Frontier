package com.deepspacedeployer.client;

import com.deepspacedeployer.blockentity.OilTankBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/**
 * 小型油仓渲染器：每帧按"那一面有没有相邻方块"隐藏对应的管道架骨骼。
 * 模型是一整块（罐体 + 六面管道架），UV 全用建模里的，不经过任何换算。
 */
public class OilTankRenderer extends GeoBlockRenderer<OilTankBlockEntity> {

    public OilTankRenderer() {
        super(new OilTankGeoModel());
    }

    @Override
    public void render(OilTankBlockEntity animatable, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        applyBoneVisibility(animatable);
        super.render(animatable, partialTick, poseStack, bufferSource, packedLight, packedOverlay);
    }

    private void applyBoneVisibility(OilTankBlockEntity be) {
        BakedGeoModel baked = this.getGeoModel().getBakedModel(this.getGeoModel().getModelResource(be));
        if (baked == null) {
            return;
        }
        OilTankGeoModel.BONES.forEach((boneName, dir) -> baked.getBone(boneName)
                .ifPresent(bone -> bone.setHidden(!be.hasNeighbor(dir))));
    }
}
