package com.deepspacedeployer.nuclear.client;

import com.deepspacedeployer.nuclear.NuclearStorageModule;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = NuclearStorageModule.ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientEvents {
    @SubscribeEvent public static void screens(RegisterMenuScreensEvent event) {
        event.register(NuclearStorageModule.STORAGE_MENU.get(), StorageScreen::new);
    }
}
