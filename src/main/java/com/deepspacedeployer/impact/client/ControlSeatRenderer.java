package com.deepspacedeployer.impact.client;

import com.deepspacedeployer.impact.ControlSeatEntity;
import com.deepspacedeployer.impact.ImpactDrillModule;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

/**
 * The chair's seat, drawn as nothing at all - but registered, which is the point.
 *
 * <p>An entity with no renderer is not an invisible entity: the render dispatcher looks up its
 * renderer, is handed null, and takes the client down with it the first time the seat is in view.
 * The chair the pilot sees is the block underneath; this is a renderer that exists so that the game
 * can look it up and be told, politely, that there is nothing to draw.
 */
public class ControlSeatRenderer extends EntityRenderer<ControlSeatEntity> {

    /** Never loaded, never painted: the seat has no picture of its own. */
    private static final ResourceLocation NOTHING =
            ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID, "textures/block/control_seat.png");

    public ControlSeatRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(ControlSeatEntity entity) {
        return NOTHING;
    }

    @Override
    public boolean shouldRender(ControlSeatEntity entity, net.minecraft.client.renderer.culling.Frustum frustum,
                                double x, double y, double z) {
        return false;
    }

}
