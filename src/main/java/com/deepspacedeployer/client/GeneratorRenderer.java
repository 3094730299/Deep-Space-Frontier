package com.deepspacedeployer.client;

import com.deepspacedeployer.power.GeneratorBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/**
 * 基础发电机渲染器。
 *
 * <p>「装 / 拆」和两段静止姿势（已装 / 未装）都由
 * {@code animations/block/generator.animation.json} + 方块实体里的动画控制器负责，
 * <b>这里只管让转子（骨骼 {@code 传动杆}，线圈就挂在它身上）跟着传动轴转</b>。</p>
 *
 * <p>为什么转子旋转不在动画里：转速是动态的（0~256 RPM，还能反转），
 * 每帧现算角度比做一堆关键帧靠谱；而且动画只动 {@code 传动杆} 的 <b>scale</b>，
 * 和这里的 <b>rotation</b> 不是同一条通道，不会互相覆盖。</p>
 *
 * <p>⚠️ 朝向完全交给 GeckoLib 的 {@code rotateBlock}（别手动 {@code pose.mulPose}，会转两遍）。
 * 如果实机里整台偏 90°/180°，在 {@link #spinRotor} 之外重写 {@code rotateBlock} 加偏移。</p>
 */
public class GeneratorRenderer extends GeoBlockRenderer<GeneratorBlockEntity> {

    /** 转子骨骼：{@code 传动杆}（美术把线圈也挂在它身上，装/拆动画缩放的就是它） */
    private static final String ROTOR_BONE = "传动杆";

    public GeneratorRenderer() {
        super(new GeneratorGeoModel());
    }

    @Override
    public void render(GeneratorBlockEntity animatable, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        // 必须在 super.render 之前改：GeckoLib 在 super.render 里才把骨骼矩阵摊开
        spinRotor(animatable);
        super.render(animatable, partialTick, poseStack, bufferSource, packedLight, packedOverlay);
    }

    /**
     * 转子跟着传动轴转。
     *
     * <ul>
     *   <li><b>没装线圈就不转</b>（老板的要求）：线圈不在位时转子是缩成 0 的，转也看不见，
     *       但省得留下一个奇怪的角度</li>
     *   <li>角度直接借 Create 的算法（{@link KineticAngle}），和旁边的传动杆同相位</li>
     *   <li>符号：{@code -} 号是让"从正面看"的旋向和 Create 传动杆一致；
     *       实机里要是发现整台反转，把这个减号去掉就行</li>
     * </ul>
     */
    private void spinRotor(GeneratorBlockEntity animatable) {
        if (!animatable.isCoilInstalled()) {
            return;
        }
        BakedGeoModel baked = this.getGeoModel().getBakedModel(
                this.getGeoModel().getModelResource(animatable));
        if (baked == null) {
            return;
        }
        float radians = -KineticAngle.radians(animatable);
        baked.getBone(ROTOR_BONE).ifPresent(bone -> bone.setRotZ(radians));
    }
}
