package com.deepspacedeployer.impact.client;

import com.deepspacedeployer.impact.ImpactDrillModule;
import com.deepspacedeployer.impact.RadioPayloads;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Client half of the radio: the panel, and the lines that arrive while it is up. */
@EventBusSubscriber(modid = ImpactDrillModule.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RadioClient {

    private static RadioScreen open;

    private RadioClient() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        // the hooks let the shared payload class stay free of client-only types
        RadioPayloads.openHook = payload -> {
            open = new RadioScreen(payload.pos(), payload.channel(), payload.key(), payload.station(),
                    payload.range(), payload.history());
            Minecraft.getInstance().setScreen(open);
        };
        RadioPayloads.incomingHook = payload -> {
            if (open != null && open.channel() == payload.channel()) {
                open.append(payload.station(), payload.who(), payload.text());
            }
        };
    }
}
