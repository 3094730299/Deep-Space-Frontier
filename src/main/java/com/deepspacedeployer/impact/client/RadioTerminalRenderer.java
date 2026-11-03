package com.deepspacedeployer.impact.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.deepspacedeployer.impact.ImpactDrillModule;
import com.deepspacedeployer.impact.RadioBlock;
import com.deepspacedeployer.impact.RadioBlockEntity;
import net.createmod.catnip.math.AngleHelper;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

/**
 * Draws the radio's shell from the packed mesh.
 *
 * <p>The prop was modelled as a one block cube sitting on y=0, so it drops straight into a block.
 * It is drawn as triangles with a flat shade per face - the top catches the light, the sides are
 * middling, the underside is dark - because a custom mesh gets none of the block model lighting.
 */
public class RadioTerminalRenderer implements BlockEntityRenderer<RadioBlockEntity> {

    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID, "textures/block/radio_terminal.png");
    /** Turn the shell to line up with the front; flip the sign if the screen faces the wrong way. */
    private static final float FACING_YAW = 0.0f;
    /** Nudge if the prop should sit slightly smaller or larger than its block. */
    private static final float SCALE = 1.0f;
    /** How dark a face pointing straight down is, against a face pointing up. */
    private static final float DARKEST = 0.55f;

    public RadioTerminalRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(RadioBlockEntity radio, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        if (!(radio.getBlockState().getBlock() instanceof RadioBlock) || !RadioTerminalMesh.ready()) {
            return;
        }
        float[] positions = RadioTerminalMesh.positions();
        float[] uvs = RadioTerminalMesh.uvs();
        int[] triangles = RadioTerminalMesh.triangles();
        int[] triangleUvs = RadioTerminalMesh.triangleUvs();

        Direction facing = radio.getBlockState().getValue(RadioBlock.FACING);
        float yaw = AngleHelper.horizontalAngle(facing) + 180.0f + FACING_YAW;

        pose.pushPose();
        pose.translate(0.5, 0.0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.scale(SCALE, SCALE, SCALE);
        pose.translate(-0.5, 0.0, -0.5);
        PoseStack.Pose frame = pose.last();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));

        for (int triangle = 0; triangle < triangles.length / 3; triangle++) {
            int a = triangles[triangle * 3];
            int b = triangles[triangle * 3 + 1];
            int c = triangles[triangle * 3 + 2];
            float ax = positions[a * 3];
            float ay = positions[a * 3 + 1];
            float az = positions[a * 3 + 2];
            float bx = positions[b * 3];
            float by = positions[b * 3 + 1];
            float bz = positions[b * 3 + 2];
            float cx = positions[c * 3];
            float cy = positions[c * 3 + 1];
            float cz = positions[c * 3 + 2];
            // face normal, then the shade it gets: a horizontal turn does not change how high a face
            // points, so this reads right for every facing
            float nx = (by - ay) * (cz - az) - (bz - az) * (cy - ay);
            float ny = (bz - az) * (cx - ax) - (bx - ax) * (cz - az);
            float nz = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
            float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            float shade = 1.0f;
            if (length > 1.0e-6f) {
                float up = ny / length;
                shade = DARKEST + (1.0f - DARKEST) * Math.max(0.0f, up);
            }
            vertex(vc, frame, ax, ay, az, uvs, triangleUvs[triangle * 3], shade, light, overlay);
            vertex(vc, frame, bx, by, bz, uvs, triangleUvs[triangle * 3 + 1], shade, light, overlay);
            vertex(vc, frame, cx, cy, cz, uvs, triangleUvs[triangle * 3 + 2], shade, light, overlay);
        }
        pose.popPose();
    }

    private void vertex(VertexConsumer vc, PoseStack.Pose frame, float x, float y, float z, float[] uvs, int uv,
                        float shade, int light, int overlay) {
        vc.addVertex(frame, x, y, z)
                .setColor(shade, shade, shade, 1.0f)
                .setUv(uvs[uv * 2], uvs[uv * 2 + 1])
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(frame, 0.0f, 1.0f, 0.0f);
    }
}
