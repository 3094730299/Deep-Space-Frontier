package com.deepspacedeployer.impact.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.deepspacedeployer.impact.ImpactDrillModule;
import com.deepspacedeployer.impact.SawBladeItem;
import com.deepspacedeployer.impact.SawmillEngineBlock;
import com.deepspacedeployer.impact.SawmillEngineBlockEntity;
import net.createmod.catnip.math.AngleHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Draws the blade mounted on a sawmill engine and spins it with the shaft.
 *
 * <p>Also draws the forward section of the heavy engine, whose three-block body does not fit
 * in one model file.
 */
public class SawmillRenderer implements BlockEntityRenderer<SawmillEngineBlockEntity> {

    private static final String[] BLADE_NAMES = {"saw_blade_small", "saw_blade_medium", "saw_blade_heavy"};

    /**
     * Front section per engine size, or null when the body fits in its own model. A block model
     * stops at one block forward, so a longer engine's arms have to be drawn separately.
     */
    private static final String[] EXTENSION_NAMES = {
            null, "sawmill_engine_medium_extension", "sawmill_engine_heavy_extension"};

    public SawmillRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(SawmillEngineBlockEntity engine, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        BlockState state = engine.getBlockState();
        if (!(state.getBlock() instanceof SawmillEngineBlock block)) {
            return;
        }
        Direction facing = state.getValue(SawmillEngineBlock.FACING);
        int engineSize = block.getSize();

        // The longer engines reach past their own model, so their front section is drawn here.
        // The section carries the arms that reach into the blade's cell, so without it the blade
        // would float in front of the engine with a gap between them.
        String extensionName = engineSize >= 2 ? EXTENSION_NAMES[engineSize - 1] : null;
        if (extensionName != null) {
            BakedModel front = model(extensionName);
            if (front != null) {
                pose.pushPose();
                pose.translate(0.5, 0.5, 0.5);
                rotateToFacing(pose, facing);
                pose.translate(0, 0, -(engineSize - 1));
                pose.translate(-0.5, -0.5, -0.5);
                renderModel(pose, buffers, state, front, light, overlay);
                pose.popPose();
            }
        }

        ItemStack stack = engine.getInstalledBlade();
        if (!(stack.getItem() instanceof SawBladeItem blade)) {
            return;
        }
        BakedModel disc = model(BLADE_NAMES[blade.getSize() - 1]);
        if (disc == null) {
            return;
        }

        pose.pushPose();
        // walk out to the blade's cell: one block past the body, centred on the engine axis
        pose.translate(0.5, 0.5, 0.5);
        rotateToFacing(pose, facing);
        pose.translate(0, 0, -engineSize);
        pose.translate(-0.5, -0.5, -0.5);
        // the blade lies flat, so it spins about the vertical axis through the cell centre
        pose.translate(0.5, 0.0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(engine.bladeAngle(partialTick)));
        pose.translate(-0.5, 0.0, -0.5);
        renderModel(pose, buffers, state, disc, light, overlay);
        pose.popPose();
    }

    private void renderModel(PoseStack pose, MultiBufferSource buffers, BlockState state,
                             BakedModel model, int light, int overlay) {
        Minecraft.getInstance()
                .getBlockRenderer()
                .getModelRenderer()
                .renderModel(pose.last(), buffers.getBuffer(RenderType.cutoutMipped()), state, model,
                        1.0f, 1.0f, 1.0f, light, overlay);
    }

    private BakedModel model(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID, "block/" + name);
        return Minecraft.getInstance().getModelManager()
                .getModel(new ModelResourceLocation(id, ImpactDrillClient.STANDALONE_VARIANT));
    }

    /** Same convention the blockstates use: the model's front points north. */
    private static void rotateToFacing(PoseStack pose, Direction facing) {
        if (facing.getAxis().isVertical()) {
            pose.mulPose(Axis.XP.rotationDegrees(facing == Direction.UP ? 90 : -90));
            return;
        }
        pose.mulPose(Axis.YP.rotationDegrees(AngleHelper.horizontalAngle(facing) + 180.0f));
    }
}
