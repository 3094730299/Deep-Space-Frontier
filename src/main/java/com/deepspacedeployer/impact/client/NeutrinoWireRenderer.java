package com.deepspacedeployer.impact.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.deepspacedeployer.impact.HullCoreBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

/**
 * The hull core draws nothing of its own.
 *
 * <p>This used to draw a line from the core out to every thruster wired to it. The wiring is not a
 * line and never was: it is a list of positions, and the thrusters work whether or not anybody can
 * see which ones they are, so the drawing was decoration - and the captain whose ship it decorated
 * said it was ugly and asked for it gone. The core itself is a block model and needs no help.
 *
 * <p>The class stays, and stays registered, because a renderer is also what tells the game this
 * block has one. It simply draws nothing now.
 */
public class NeutrinoWireRenderer implements BlockEntityRenderer<HullCoreBlockEntity> {

    public NeutrinoWireRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(HullCoreBlockEntity core, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light, int overlay) {
    }
}
