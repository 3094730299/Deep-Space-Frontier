package com.deepspacedeployer.impact.client;

import com.deepspacedeployer.impact.ImpactDrillModule;
import com.deepspacedeployer.impact.NeutrinoConnectorItem;
import com.deepspacedeployer.impact.NeutrinoPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Client half of the neutrino connector: the mouse wheel turns its mode over.
 *
 * <p>Holding the connector takes the wheel away from the hotbar, which is the point - reaching for
 * the next slot is not something to do by accident while wiring a ship up - and the mode goes round
 * in both directions.
 */
@EventBusSubscriber(modid = ImpactDrillModule.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class NeutrinoClient {

    private NeutrinoClient() {
    }

    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        ItemStack held = held(player);
        if (held == null) {
            return;
        }
        double delta = event.getScrollDeltaY();
        if (delta == 0.0) {
            return;
        }
        // the wheel is spent on the connector, so the hotbar stays where it is
        event.setCanceled(true);
        int next = Math.floorMod(NeutrinoConnectorItem.mode(held) + (delta > 0.0 ? 1 : -1),
                NeutrinoConnectorItem.MODES);
        // turn it here so that spinning the wheel twice quickly runs through both modes, then tell
        // the server, which sets the same thing on the real stack
        NeutrinoConnectorItem.setMode(held, next);
        PacketDistributor.sendToServer(new NeutrinoPayloads.SetMode(next));
    }

    private static ItemStack held(Player player) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof NeutrinoConnectorItem) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        return off.getItem() instanceof NeutrinoConnectorItem ? off : null;
    }
}
