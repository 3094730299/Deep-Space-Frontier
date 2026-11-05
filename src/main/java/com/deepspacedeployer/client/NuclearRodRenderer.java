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
 * <p>模型只有一份（{@code nuclear_rod_15}，rod0~rod14），根数 = 显示前 N 根，
 * 和油仓管架同一套做法。</p>
 */
public class NuclearRodRenderer extends GeoBlockRenderer<NuclearRodBlockEntity> {

    /** geo 里实际存在的骨骼数（rod0 ~ rod14）。 */
    private static final int MODEL_ROD_BONES = 15;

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
     * 第 {@code i} 根骨骼在 {@code i >= count} 时隐藏。
     *
     * <p>{@code count} 能到 16，但模型只有 15 根骨头，{@code rod15} 查不到就跳过
     * （见 docs/交接 里"第 16 根 geo 缺一份"）。</p>
     */
    private void applyBoneVisibility(NuclearRodBlockEntity be) {
        BakedGeoModel baked = this.getGeoModel().getBakedModel(this.getGeoModel().getModelResource(be));
        if (baked == null) {
            return;
        }
        int count = be.getBlockState().getValue(NuclearRodBlock.COUNT);
        for (int i = 0; i < MODEL_ROD_BONES; i++) {
            final int index = i;
            baked.getBone(NuclearRodGeoModel.BONE_PREFIX + index)
                    .ifPresent(bone -> bone.setHidden(index >= count));
        }
    }
}
