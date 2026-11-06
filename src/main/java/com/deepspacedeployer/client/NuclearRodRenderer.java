package com.deepspacedeployer.client;

import com.deepspacedeployer.nuclear.NuclearRodBlock;
import com.deepspacedeployer.nuclear.NuclearRodBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/**
 * 核料棒渲染器：每帧按 {@code count} 藏掉模型里多出来的 {@code rodN} 骨骼。
 *
 * <p>模型只有一份（{@code nuclear_rod}，{@code rod1}~{@code rod20}），根数 = 显示前 N 根，
 * 和油仓管架同一套做法。</p>
 */
public class NuclearRodRenderer extends GeoBlockRenderer<NuclearRodBlockEntity> {

    /** geo 里实际存在的骨骼数（rod1 ~ rod20）。 */
    private static final int MODEL_ROD_BONES = NuclearRodBlock.MAX_COUNT;

    public NuclearRodRenderer() {
        super(new NuclearRodGeoModel());
    }

    @Override
    public void render(NuclearRodBlockEntity animatable, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        applyBoneVisibility(animatable);
        super.render(animatable, partialTick, poseStack, bufferSource, packedLight, packedOverlay);
    }

    /**
     * 第 {@code n} 根（骨骼名 {@code rod<n>}，<b>1 基</b>）在 {@code n > count} 时隐藏。
     *
     * <p>例如 {@code count = 3}：rod1/rod2/rod3 露出来，rod4~rod20 藏掉。</p>
     */
    private void applyBoneVisibility(NuclearRodBlockEntity be) {
        BakedGeoModel baked = this.getGeoModel().getBakedModel(this.getGeoModel().getModelResource(be));
        if (baked == null) {
            return;
        }
        int count = be.getBlockState().getValue(NuclearRodBlock.COUNT);
        for (int n = 1; n <= MODEL_ROD_BONES; n++) {
            final int index = n;
            baked.getBone(NuclearRodGeoModel.BONE_PREFIX + n)
                    .ifPresent(bone -> bone.setHidden(index > count));
        }
    }
}
