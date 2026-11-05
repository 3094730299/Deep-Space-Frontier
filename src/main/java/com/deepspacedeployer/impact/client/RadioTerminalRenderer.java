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

    @Override
    public void render(RadioBlockEntity animatable, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int packedLight, int packedOverlay) {
        pose.pushPose();
        Direction facing = animatable.getBlockState().getValue(RadioBlock.FACING);
        float yaw = switch (facing) {
            case EAST -> 90.0F;
            case SOUTH -> 180.0F;
            case WEST -> 270.0F;
            default -> 0.0F;
        };
        pose.translate(0.5D, 0.0D, 0.5D);
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.translate(-0.5D, 0.0D, -0.5D);
        super.render(animatable, partialTick, pose, buffers, packedLight, packedOverlay);
        pose.popPose();
    }
}
