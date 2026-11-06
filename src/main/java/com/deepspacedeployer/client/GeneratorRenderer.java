package com.deepspacedeployer.client;

import com.deepspacedeployer.power.GeneratorBlock;
import com.deepspacedeployer.power.GeneratorBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;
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
 * 如果实机里整台偏 90°/180°，重写 {@code rotateBlock} 加偏移。</p>
 */
public class GeneratorRenderer extends GeoBlockRenderer<GeneratorBlockEntity> {

    /** 转子骨骼：{@code 传动杆}（美术把线圈也挂在它身上，装/拆动画缩放的就是它） */
    private static final String ROTOR_BONE = "传动杆";

    /**
     * 转子的额外符号：<b>-1 = 和 Create 的 {@code getAngleForBe} 反号</b>（再乘朝向符号，见
     * {@link #spinSign}）。真机要是又反了，把这个数改成 {@code +1} 就行，别的别动。
     */
    private static final float ROTOR_SPIN = -1.0F;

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
     * 转子跟着传动轴转，<b>旋向和旁边的 Create 传动杆一致</b>。
     *
     * <p>为什么必须乘朝向符号（2026-11-07 老板报"转反了"才补上的）：
     * Create 画传动杆是绕<b>世界轴的正方向</b>转 {@code +angle}
     * （{@code rotateCentered(angle, Direction.get(POSITIVE, axis))}），而我们的骨骼
     * {@code setRotZ} 是在<b>模型空间</b>里绕模型 Z 轴转，模型的 Z 轴朝哪儿取决于 GeckoLib
     * 的 {@code rotateBlock(facing)}：</p>
     * <ul>
     *   <li>{@code facing=north}：不动模型 → 模型 +Z = 世界 +Z（南）= Create 的正方向 → 要 <b>+angle</b></li>
     *   <li>{@code facing=south}：模型转 180° → 模型 +Z = 世界 −Z → 要 <b>−angle</b></li>
     *   <li>{@code facing=east/west}（轴 = X）：同样差一个符号</li>
     * </ul>
     * <p>{@code spinSign()} 正好是"朝向在轴的正半轴 → +1，负半轴 → −1"，乘上去就把两种情况统一了。
     * 电动发动机渲染器用的是同一个式子（{@code -createAngle * spinSign}），已验证过。</p>
     *
     * <p>另外<b>没装线圈就不转</b>（老板的要求）：没线圈时转子骨骼缩成 0，转也看不见。</p>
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
        float radians = ROTOR_SPIN * KineticAngle.radians(animatable) * spinSign(animatable);
        baked.getBone(ROTOR_BONE).ifPresent(bone -> bone.setRotZ(radians));
    }

    /** 朝向指向轴的正半轴（南 / 东）为 +1，负半轴（北 / 西）为 −1。 */
    private static float spinSign(GeneratorBlockEntity animatable) {
        Direction facing = animatable.getBlockState().getValue(GeneratorBlock.HORIZONTAL_FACING);
        return facing.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0F : -1.0F;
    }
}
