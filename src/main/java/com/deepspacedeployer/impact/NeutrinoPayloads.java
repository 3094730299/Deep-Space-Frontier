package com.deepspacedeployer.impact;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * The one message the neutrino connector needs: a player turned the mode over with the mouse wheel.
 *
 * <p>The client changes its own copy of the stack straight away so that spinning the wheel twice
 * quickly runs through both modes rather than sending the same one twice, and the server sets the
 * same value on the real stack, which is what the tooltip everyone sees is drawn from.
 */
@EventBusSubscriber(modid = ImpactDrillModule.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class NeutrinoPayloads {

    private NeutrinoPayloads() {
    }

    /** Client to server: the connector's mode was turned over. */
    public record SetMode(int mode) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<SetMode> TYPE =
                new CustomPacketPayload.Type<>(
                        ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID, "neutrino_mode"));
        public static final StreamCodec<ByteBuf, SetMode> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SetMode::mode,
                SetMode::new);

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Writes the mode onto the connector in either hand, if that is what is being held. */
    public static boolean apply(Player player, int mode) {
        for (ItemStack stack : new ItemStack[]{player.getMainHandItem(), player.getOffhandItem()}) {
            if (stack.getItem() instanceof NeutrinoConnectorItem) {
                NeutrinoConnectorItem.setMode(stack, mode);
                player.displayClientMessage(Component.translatable("deepspacedeployer.connector.mode",
                        NeutrinoConnectorItem.modeName(mode)), true);
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(SetMode.TYPE, SetMode.CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) {
                        apply(player, payload.mode());
                    }
                }));
    }
}
