package com.deepspacedeployer.impact;

import io.netty.buffer.ByteBuf;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * The small messages the radio needs: the server telling a client to open the set's panel, the
 * panel saving its dial, its key and its name, the panel sending a line, the panel saying which
 * channel the player is listening to, and the set handing a line to whoever is by it.
 */
@EventBusSubscriber(modid = ImpactDrillModule.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class RadioPayloads {

    /** Filled in by the client setup so this common class never names a client type. */
    public static Consumer<Open> openHook = payload -> {
    };
    public static Consumer<Incoming> incomingHook = payload -> {
    };

    private RadioPayloads() {
    }

    /** Server to client: open the panel. */
    public record Open(BlockPos pos, int channel, String key, String station, int range, String history)
            implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<Open> TYPE =
                new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID, "radio_open"));
        public static final StreamCodec<ByteBuf, Open> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Open::pos,
                ByteBufCodecs.VAR_INT, Open::channel,
                ByteBufCodecs.STRING_UTF8, Open::key,
                ByteBufCodecs.STRING_UTF8, Open::station,
                ByteBufCodecs.VAR_INT, Open::range,
                ByteBufCodecs.STRING_UTF8, Open::history,
                Open::new);

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: the dial, the key and the name the player set. */
    public record Configure(BlockPos pos, int channel, String key, String station)
            implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<Configure> TYPE =
                new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID, "radio_configure"));
        public static final StreamCodec<ByteBuf, Configure> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Configure::pos,
                ByteBufCodecs.VAR_INT, Configure::channel,
                ByteBufCodecs.STRING_UTF8, Configure::key,
                ByteBufCodecs.STRING_UTF8, Configure::station,
                Configure::new);

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: a line to put on the air. */
    public record Send(BlockPos pos, String text) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<Send> TYPE =
                new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID, "radio_send"));
        public static final StreamCodec<ByteBuf, Send> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Send::pos,
                ByteBufCodecs.STRING_UTF8, Send::text,
                Send::new);

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: the channel this player has a panel open on, 0 when it closes. */
    public record Listen(int channel) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<Listen> TYPE =
                new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID, "radio_listen"));
        public static final StreamCodec<ByteBuf, Listen> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Listen::channel,
                Listen::new);

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server to client: a line that arrived on the set's frequency. */
    public record Incoming(int channel, String station, String who, String text)
            implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<Incoming> TYPE =
                new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID, "radio_incoming"));
        public static final StreamCodec<ByteBuf, Incoming> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Incoming::channel,
                ByteBufCodecs.STRING_UTF8, Incoming::station,
                ByteBufCodecs.STRING_UTF8, Incoming::who,
                ByteBufCodecs.STRING_UTF8, Incoming::text,
                Incoming::new);

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(Open.TYPE, Open.CODEC, (payload, context) ->
                context.enqueueWork(() -> openHook.accept(payload)));
        registrar.playToClient(Incoming.TYPE, Incoming.CODEC, (payload, context) ->
                context.enqueueWork(() -> incomingHook.accept(payload)));
        registrar.playToServer(Configure.TYPE, Configure.CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player
                            && player.level().getBlockEntity(payload.pos()) instanceof RadioBlockEntity radio) {
                        radio.setChannel(payload.channel());
                        radio.setKey(payload.key());
                        radio.setStation(payload.station());
                        player.displayClientMessage(
                                net.minecraft.network.chat.Component.translatable("deepspacedeployer.radio.tuned",
                                        radio.channel(), RadioBlockEntity.reach(radio)), true);
                    }
                }));
        registrar.playToServer(Listen.TYPE, Listen.CODEC, (payload, context) ->
                context.enqueueWork(() -> RadioBlockEntity.setListening(context.player(), payload.channel())));
        registrar.playToServer(Send.TYPE, Send.CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player
                            && player.level().getBlockEntity(payload.pos()) instanceof RadioBlockEntity radio
                            && player.position().distanceTo(Vec3.atCenterOf(payload.pos())) < 12.0) {
                        RadioBlockEntity.relay(player.level(), radio, payload.text(), player);
                    }
                }));
    }
}
