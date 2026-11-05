package com.deepspacedeployer.impact.client;

import com.deepspacedeployer.impact.RadioBlock;
import com.deepspacedeployer.impact.RadioBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/** 电台渲染器：GeckoLib 模型 + 按方块朝向转正。 */
public class RadioTerminalRenderer extends GeoBlockRenderer<RadioBlockEntity> {

    public RadioTerminalRenderer() {
        super(new RadioGeoModel());
    }

    /**
     * 模型基准朝向偏移：0 = 把模型当作"正面朝北"来算。
     *
     * <p>如果整体转了 180°（屏幕朝反了），把它改成 180 再进游戏看；
     * 转 90° 就写 90。</p>
     */
    private static final float YAW_OFFSET = 0.0F;

    @Override
    public void render(RadioBlockEntity animatable, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int packedLight, int packedOverlay) {
        pose.pushPose();
        Direction facing = animatable.getBlockState().getValue(RadioBlock.FACING);
        // 标准写法：模型正面按"朝北"处理，绕方块中心旋转到 FACING
        float yaw = 180.0F - facing.toYRot() + YAW_OFFSET;
        pose.translate(0.5D, 0.0D, 0.5D);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.translate(-0.5D, 0.0D, -0.5D);
        super.render(animatable, partialTick, pose, buffers, packedLight, packedOverlay);
        pose.popPose();
    }
}
