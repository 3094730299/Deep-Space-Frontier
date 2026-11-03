package com.deepspacedeployer.impact.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.deepspacedeployer.impact.DrillBitBlockItem;
import com.deepspacedeployer.impact.ImpactDrillModule;
import com.deepspacedeployer.impact.ImpactMotorBlock;
import com.deepspacedeployer.impact.ImpactMotorBlockEntity;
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
 * Draws the drill bit mounted on a motor and punches it forward while the motor works.
 *
 * <p>A block entity renderer starts with the pose at the block corner and block model
 * geometry is expressed in the block's own 0..1 cube, so the transform has to walk out to
 * the bit's cell and back rather than simply offset the model.
 */
public class ImpactMotorRenderer implements BlockEntityRenderer<ImpactMotorBlockEntity> {

    public ImpactMotorRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(ImpactMotorBlockEntity motor, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        ItemStack stack = motor.getInstalledBit();
        if (!(stack.getItem() instanceof DrillBitBlockItem bit)) {
            return;
        }
        int length = bit.getLength();
        BakedModel main = model(length == 3 ? "long_drill_bit"
                : length == 2 ? "medium_drill_bit" : "short_drill_bit");
        if (main == null) {
            return;
        }

        BlockState state = motor.getBlockState();
        Direction facing = state.getValue(ImpactMotorBlock.FACING);
        float punch = motor.punchPixels(partialTick) / 16.0f;

        pose.pushPose();
        // pose sits at the motor's corner: go to the motor centre, turn, then walk one cell
        // forward into the bit's own cell and back down to that cell's corner
        pose.translate(0.5, 0.5, 0.5);
        rotateToFacing(pose, facing);
        pose.translate(0, 0, -1.0);
        pose.translate(-0.5, -0.5, -0.5);
        // the model's front points at -Z, matching the blockstates
        pose.translate(0, 0, -punch);
        renderModel(pose, buffers, state, main, light, overlay);

        // A bit may only reach one block past its own cell in a single model, so the long
        // bit's third block is a second model drawn another block ahead.
        if (length == 3) {
            BakedModel extension = model("long_drill_bit_extension");
            if (extension != null) {
                pose.pushPose();
                pose.translate(0, 0, -2.0f);
                renderModel(pose, buffers, state, extension, light, overlay);
                pose.popPose();
            }
        }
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
        // must match the variant the model was registered with
        return Minecraft.getInstance().getModelManager()
                .getModel(new ModelResourceLocation(id, ImpactDrillClient.STANDALONE_VARIANT));
    }

    /**
     * Turns the north-facing model to match the blockstate rotation.
     *
     * <p>PoseStack rotations run opposite to the angles a blockstate writes down: a
     * blockstate says {@code y=90} for east while the pose stack needs -90. catnip's
     * {@code horizontalAngle} plus 180 lands exactly on the blockstate convention (for a
     * model whose front is north), so that is used for the horizontal case; the vertical
     * cases are the same flip by hand.
     */
    private static void rotateToFacing(PoseStack pose, Direction facing) {
        if (facing.getAxis().isVertical()) {
            // blockstate uses x=270 for up and x=90 for down
            pose.mulPose(Axis.XP.rotationDegrees(facing == Direction.UP ? 90 : -90));
            return;
        }
        pose.mulPose(Axis.YP.rotationDegrees(AngleHelper.horizontalAngle(facing) + 180.0f));
    }
}
