package com.deepspacedeployer.impact.client;

import com.deepspacedeployer.impact.ImpactDrillModule;
import com.deepspacedeployer.impact.ImpactDrillRegistry;
import com.deepspacedeployer.impact.MultiToolItem;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;

/** Client wiring: the drill bit renderer and the extra tip models it draws. */
@EventBusSubscriber(modid = ImpactDrillModule.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ImpactDrillClient {

    /** Variant NeoForge requires for models registered outside a blockstate. */
    public static final String STANDALONE_VARIANT = "standalone";

    private ImpactDrillClient() {
    }

    /**
     * Hands the multi-tool the way to open the settings.
     *
     * <p>Through a hook rather than a call, so the item - which a dedicated server loads too - never
     * names a screen at all: the server leaves this unwired, and its half of the item is a right-click
     * that does nothing, which is all a server could do with a screen anyway.
     */
    @SubscribeEvent
    public static void registerScreens(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MultiToolItem.opener = HullCoreScreen::open);
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ImpactDrillRegistry.IMPACT_MOTOR_BE.get(), ImpactMotorRenderer::new);
        event.registerBlockEntityRenderer(ImpactDrillRegistry.SAWMILL_BE.get(), SawmillRenderer::new);
        event.registerBlockEntityRenderer(ImpactDrillRegistry.CHAIN_BAR_BE.get(), ChainBarRenderer::new);
        event.registerBlockEntityRenderer(ImpactDrillRegistry.CABLE_CONNECTOR_BE.get(),
                CableConnectorRenderer::new);
        // the flight blocks only exist where Sable does, so neither does their renderer
        if (ImpactDrillRegistry.HULL_CORE_BE != null) {
            event.registerBlockEntityRenderer(ImpactDrillRegistry.HULL_CORE_BE.get(),
                    NeutrinoWireRenderer::new);
        }
        if (ImpactDrillRegistry.CONTROL_SEAT_ENTITY != null) {
            // no picture, but it has to be registered: see the renderer for what happens without it
            event.registerEntityRenderer(ImpactDrillRegistry.CONTROL_SEAT_ENTITY.get(), ControlSeatRenderer::new);
        }
        if (ImpactDrillRegistry.SMALL_THRUSTER_BE != null) {
            event.registerBlockEntityRenderer(ImpactDrillRegistry.SMALL_THRUSTER_BE.get(),
                    SmallThrusterRenderer::new);
        }
        // 电台：新导出的 geo（GeckoLib 渲染）
        event.registerBlockEntityRenderer(ImpactDrillRegistry.RADIO_BE.get(),
                ctx -> new RadioTerminalRenderer());
    }

    @SubscribeEvent
    public static void registerAdditionalModels(ModelEvent.RegisterAdditional event) {
        // The motor draws the mounted bit itself, the sawmill draws its blade and the front of the
        // longer engines, and the chain bar draws its own length, so all of those have to be baked
        // explicitly. NeoForge rejects anything but the "standalone" variant here.
        for (String name : new String[]{"short_drill_bit", "medium_drill_bit", "long_drill_bit",
                "long_drill_bit_extension", "saw_blade_small", "saw_blade_medium", "saw_blade_heavy",
                "sawmill_engine_medium_extension", "sawmill_engine_heavy_extension",
                "chain_bar_segment", "chain_bar_tip", "saw_chain_link",
                "saw_chain_upper", "saw_chain_lower",
                // the thruster's moving half: a block model cannot turn, so the housing and the
                // throat are models of their own and the renderer swings them
                "small_thruster_yaw", "small_thruster_pitch"}) {
            event.register(new ModelResourceLocation(
                    ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID, "block/" + name),
                    STANDALONE_VARIANT));
        }
    }
}
