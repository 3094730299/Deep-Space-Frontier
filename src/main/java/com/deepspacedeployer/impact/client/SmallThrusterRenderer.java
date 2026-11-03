package com.deepspacedeployer.impact.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.deepspacedeployer.impact.ImpactDrillModule;
import com.deepspacedeployer.impact.SmallThrusterBlock;
import com.deepspacedeployer.impact.SmallThrusterBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/**
 * Draws the moving half of the thruster: the housing that turns and the throat that tilts inside it.
 *
 * <p>Neither can be in the block model. A block model is baked once into the chunk mesh and nothing
 * can turn it afterwards, so a thruster whose throat swings has to be split in two - the still parts
 * belong to the block, and the moving parts are models of their own, drawn here every frame with the
 * angles the law last asked for.
 *
 * <p>Two hinges, nested the way the model has them: the throat tilts about its own sideways axis,
 * and the housing carries it round the vertical. Both are the model's own axes in the block's own
 * space, with the direction the block faces already applied; the turn about the vertical is negated
 * on the way in, because the model points its throat opposite to the direction it pushes.
 */
public class SmallThrusterRenderer implements BlockEntityRenderer<SmallThrusterBlockEntity> {

    /** The glow at the mouth of the throat while it is firing. */
    private static final ResourceLocation GLOW = ResourceLocation.fromNamespaceAndPath(
            ImpactDrillModule.MOD_ID, "textures/block/neutrino_wire.png");

    /** Where the throat is pivotally held, in blocks: just above the base of its own body. */
    private static final float HINGE_Y = 4.0f / 16.0f;
    /** Where the mouth of the throat is, which is where the exhaust leaves. */
    private static final float MOUTH_Y = 5.9f / 16.0f;
    /** Where the middle of the block is, which is what the housing turns about. */
    private static final float MIDDLE = 0.5f;
    /** How wide the glow is at full throttle, in blocks. */
    private static final float GLOW_WIDTH = 0.16f;

    public SmallThrusterRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(SmallThrusterBlockEntity thruster, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light, int overlay) {
        Direction facing = thruster.getBlockState().getValue(SmallThrusterBlock.FACING);
        float yaw = (float) thruster.aimYaw(partialTick);
        float pitch = (float) thruster.aimPitch(partialTick);
        float firing = (float) Math.max(0.0, Math.min(1.0, thruster.effectiveThrottle()));

        pose.pushPose();
        placeOnFace(pose, facing);
        // the housing, turned about the middle of the block
        pose.pushPose();
        turnAboutMiddle(pose, yaw);
        draw(pose, buffers, model("small_thruster_yaw"), light);
        pose.popPose();
        // the throat, tilted on its hinge first and then carried round by the housing
        pose.pushPose();
        turnAboutMiddle(pose, yaw);
        pose.translate(0.0f, HINGE_Y, MIDDLE);
        pose.mulPose(Axis.XP.rotation(pitch));
        pose.translate(0.0f, -HINGE_Y, -MIDDLE);
        draw(pose, buffers, model("small_thruster_pitch"), light);
        if (firing > 0.05f) {
            glow(pose, buffers, firing);
        }
        pose.popPose();
        pose.popPose();
    }

    /** One of the moving models, baked and registered as a standalone variant. */
    private BakedModel model(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID, "block/" + name);
        return Minecraft.getInstance().getModelManager()
                .getModel(new ModelResourceLocation(id, ImpactDrillClient.STANDALONE_VARIANT));
    }

    /** The same turn the block state gives the base, so the moving half follows the still half. */
    private void placeOnFace(PoseStack pose, Direction facing) {
        pose.translate(MIDDLE, MIDDLE, MIDDLE);
        switch (facing) {
            case UP -> {
            }
            case DOWN -> pose.mulPose(Axis.XP.rotationDegrees(180.0f));
            case NORTH -> pose.mulPose(Axis.XP.rotationDegrees(90.0f));
            case SOUTH -> pose.mulPose(Axis.XP.rotationDegrees(270.0f));
            case EAST -> {
                pose.mulPose(Axis.XP.rotationDegrees(90.0f));
                pose.mulPose(Axis.YP.rotationDegrees(90.0f));
            }
            case WEST -> {
                pose.mulPose(Axis.XP.rotationDegrees(90.0f));
                pose.mulPose(Axis.YP.rotationDegrees(270.0f));
            }
        }
        pose.translate(-MIDDLE, -MIDDLE, -MIDDLE);
    }

    /**
     * Turns about the vertical line through the middle of the block.
     *
     * <p>Negated on the way in: the law measures this angle about the direction the nozzle pushes,
     * and the model points its throat the opposite way, so the same swing comes out the other way
     * round. The tilt does not care - a vector and its opposite turn the same way about a sideways
     * hinge - which is why only one of the two is negated here.
     */
    private void turnAboutMiddle(PoseStack pose, float yaw) {
        pose.translate(MIDDLE, 0.0f, MIDDLE);
        pose.mulPose(Axis.YP.rotation(-yaw));
        pose.translate(-MIDDLE, 0.0f, -MIDDLE);
    }

    /** The exhaust, while there is any: a bright sheet across the mouth that grows with the throttle. */
    private void glow(PoseStack pose, MultiBufferSource buffers, float firing) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucentEmissive(GLOW));
        pose.pushPose();
        pose.translate(0.0f, MOUTH_Y, 0.0f);
        pose.mulPose(Axis.XP.rotationDegrees(90.0f));
        Matrix4f matrix = pose.last().pose();
        float half = GLOW_WIDTH * firing;
        float r = 0.45f + 0.5f * firing;
        float g = 0.85f + 0.15f * firing;
        float b = 1.0f;
        vertex(vc, matrix, -half, -half, r, g, b, 0.0f, 0.0f);
        vertex(vc, matrix, -half, half, r, g, b, 0.0f, 1.0f);
        vertex(vc, matrix, half, half, r, g, b, 1.0f, 1.0f);
        vertex(vc, matrix, half, -half, r, g, b, 1.0f, 0.0f);
        pose.popPose();
    }

    private void vertex(VertexConsumer vc, Matrix4f matrix, float x, float y,
                        float r, float g, float b, float u, float v) {
        vc.addVertex(matrix, x, y, 0.0f)
                .setColor(r, g, b, 0.85f)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(0.0f, 1.0f, 0.0f);
    }

    private void draw(PoseStack pose, MultiBufferSource buffers, BakedModel model, int light) {
        if (model == null) {
            return;
        }
        Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(
                pose.last(), buffers.getBuffer(RenderType.cutout()), null, model,
                1.0f, 1.0f, 1.0f, light, OverlayTexture.NO_OVERLAY);
    }
}
