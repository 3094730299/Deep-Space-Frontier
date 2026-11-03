package com.deepspacedeployer.impact.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.deepspacedeployer.impact.ChainBarBlock;
import com.deepspacedeployer.impact.ChainBarBlockEntity;
import com.deepspacedeployer.impact.ImpactDrillModule;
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
import net.minecraft.world.level.block.state.BlockState;
/**
 * Draws the chain bar: the bar is a fixed segment repeated as often as its length says, the last
 * one a nose, and the chain runs around the lot when one is fitted.
 *
 * <p>The bar's own block model is only the housing it hangs from, so the reach can change at any
 * time without a new blockstate.
 */
public class ChainBarRenderer implements BlockEntityRenderer<ChainBarBlockEntity> {

    private static final String SEGMENT = "chain_bar_segment";
    private static final String TIP = "chain_bar_tip";
    private static final String CHAIN_UPPER = "saw_chain_upper";
    private static final String CHAIN_LOWER = "saw_chain_lower";
    private static final String CHAIN_TIP = "saw_chain_tip";
    private static final String CHAIN_REAR = "saw_chain_rear";
    /** One link of the reworked chain spans two texels, so the slide wraps there. */
    private static final double LINK_PITCH = 2.0;

    public ChainBarRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(ChainBarBlockEntity bar, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        BlockState state = bar.getBlockState();
        if (!(state.getBlock() instanceof ChainBarBlock)) {
            return;
        }
        Direction facing = state.getValue(ChainBarBlock.FACING);
        int length = bar.getLength();
        boolean chained = !bar.getChain().isEmpty();

        for (int step = 0; step < length; step++) {
            BakedModel piece = model(step == length - 1 ? TIP : SEGMENT);
            if (piece != null) {
                draw(pose, buffers, state, piece, facing, step, 0.0, light, overlay);
            }
        }
        if (!chained) {
            return;
        }
        // The chain is the two runs the user modelled: the upper run and the lower run as separate
        // models, slid past each other in opposite directions. The distance they travel comes from
        // the same chain offset the shaft speed feeds, so the chain runs faster when the bar is
        // driven faster; it wraps once per link, which is what makes it read as an endless chain.
        float phase = bar.chainOffset(partialTick);
        double slide = (phase * LINK_PITCH) % LINK_PITCH;
        BakedModel upper = model(CHAIN_UPPER);
        BakedModel lower = model(CHAIN_LOWER);
        for (int step = 0; step < length; step++) {
            if (upper != null) {
                draw(pose, buffers, state, upper, facing, step, slide, light, overlay);
            }
            if (lower != null) {
                draw(pose, buffers, state, lower, facing, step, -slide, light, overlay);
            }
        }
        // the two vertical closers at the nose and the drive end are gone: the chain simply stops
    }

    private void draw(PoseStack pose, MultiBufferSource buffers, BlockState state, BakedModel model,
                      Direction facing, int steps, double slide, int light, int overlay) {
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        rotateToFacing(pose, facing);
        pose.translate(0, 0, -steps - slide / 16.0);
        pose.translate(-0.5, -0.5, -0.5);
        Minecraft.getInstance()
                .getBlockRenderer()
                .getModelRenderer()
                .renderModel(pose.last(), buffers.getBuffer(RenderType.cutoutMipped()), state, model,
                        1.0f, 1.0f, 1.0f, light, overlay);
        pose.popPose();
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
