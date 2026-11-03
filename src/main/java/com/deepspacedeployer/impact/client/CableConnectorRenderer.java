package com.deepspacedeployer.impact.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.deepspacedeployer.impact.CableConnectorBlockEntity;
import com.deepspacedeployer.impact.ImpactDrillModule;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

/**
 * Draws the cable itself: a sagging strand from this connector's centre to the far end's centre.
 *
 * <p>The far end is handed over as an offset in this block's own frame, so the strand comes out
 * right wherever the two ends are - the same structure, another structure roaming the sky, or the
 * main level - and it is redrawn every frame, so a structure in flight trails its cable along.
 */
public class CableConnectorRenderer implements BlockEntityRenderer<CableConnectorBlockEntity> {

    private static final ResourceLocation CABLE =
            ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID, "textures/block/cable.png");
    /** One ribbon is one texel wide out of the 16 px sheet. */
    private static final float RIBBON = 1.0f / 16.0f;
    private static final int SEGMENTS = 14;

    public CableConnectorRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(CableConnectorBlockEntity cable, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light, int overlay) {
        if (!cable.isLinked()) {
            return;
        }
        Vector3f start = new Vector3f(0.5f, 0.5f, 0.5f);
        Vector3f end = new Vector3f(0.5f + cable.deltaX(partialTick),
                0.5f + cable.deltaY(partialTick), 0.5f + cable.deltaZ(partialTick));
        double span = Math.sqrt(end.x * end.x + end.y * end.y + end.z * end.z);
        if (span < 0.2) {
            return;
        }
        // the strand hangs: the longer the run, the deeper the middle drops, in this block's frame
        float sag = (float) Math.min(1.6, span * 0.08);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(CABLE));
        PoseStack.Pose frame = pose.last();

        Vector3f previous = new Vector3f(start);
        for (int step = 1; step <= SEGMENTS; step++) {
            float t = step / (float) SEGMENTS;
            Vector3f point = new Vector3f(
                    start.x + (end.x - start.x) * t,
                    start.y + (end.y - start.y) * t - sag * (float) Math.sin(Math.PI * t),
                    start.z + (end.z - start.z) * t);
            segment(vc, frame, previous, point, light, (step - 1) * 2.0f, step * 2.0f);
            previous = point;
        }
    }

    /** One length of cable: two ribbons crossed so it reads as round from any angle. */
    private void segment(VertexConsumer vc, PoseStack.Pose frame, Vector3f from, Vector3f to,
                         int light, float v0, float v1) {
        Vector3f direction = new Vector3f(to).sub(from);
        if (direction.lengthSquared() < 1.0e-6f) {
            return;
        }
        direction.normalize();
        Vector3f reference = Math.abs(direction.y) > 0.9f ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
        Vector3f side = new Vector3f(direction).cross(reference).normalize().mul(RIBBON);
        Vector3f other = new Vector3f(direction).cross(side).normalize().mul(RIBBON);
        ribbon(vc, frame, from, to, side, light, v0, v1);
        ribbon(vc, frame, from, to, other, light, v0, v1);
    }

    private void ribbon(VertexConsumer vc, PoseStack.Pose frame, Vector3f from, Vector3f to, Vector3f side,
                        int light, float v0, float v1) {
        float r = 0.79f;
        float g = 0.55f;
        float b = 0.31f;
        vertex(vc, frame, from.x - side.x, from.y - side.y, from.z - side.z, 0, v0, r, g, b, light);
        vertex(vc, frame, to.x - side.x, to.y - side.y, to.z - side.z, 0, v1, r, g, b, light);
        vertex(vc, frame, to.x + side.x, to.y + side.y, to.z + side.z, RIBBON * 4, v1, r, g, b, light);
        vertex(vc, frame, from.x + side.x, from.y + side.y, from.z + side.z, RIBBON * 4, v0, r, g, b, light);
    }

    private void vertex(VertexConsumer vc, PoseStack.Pose frame, float x, float y, float z, float u, float v,
                        float r, float g, float b, int light) {
        vc.addVertex(frame, x, y, z)
                .setColor(r, g, b, 1.0f)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(frame, 0.0f, 1.0f, 0.0f);
    }

    @Override
    public boolean shouldRenderOffScreen(CableConnectorBlockEntity cable) {
        // the strand reaches well outside this block, so it must not be culled with it
        return true;
    }
}
