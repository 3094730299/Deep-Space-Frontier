package com.deepspacedeployer.impact;

import io.netty.buffer.ByteBuf;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * The two small messages the star-ship mode needs: the pilot's hands going up to the core, and the
 * core telling a client whether it is the one at the controls.
 *
 * <p>Six axes and two switches rather than the score of buttons the pack's other flight controller
 * sends, because this one is flown from the keyboard and the moving about is done with the game's
 * own movement keys. Written out a field at a time rather than composed: a composite of this many
 * parts reads as a list of anonymous getters, and an axis added in the wrong place in one of those
 * silently swaps two of them.
 */
@EventBusSubscriber(modid = ImpactDrillModule.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class PilotPayloads {

    /** Filled in by the client setup so this common class never names a client type. */
    public static Consumer<Taken> takenHook = payload -> {
    };

    private PilotPayloads() {
    }

    /** Client to server: what the pilot is asking for, -1 to 1 on each axis. */
    public record Order(BlockPos pos, float forward, float sideways, float upward,
                        float pitch, float yaw, float roll, boolean autoLevel)
            implements CustomPacketPayload {

        public static final CustomPacketPayload.Type<Order> TYPE = new CustomPacketPayload.Type<>(
                ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID, "pilot_order"));

        public static final StreamCodec<ByteBuf, Order> CODEC = StreamCodec.of(
                (buf, order) -> {
                    BlockPos.STREAM_CODEC.encode(buf, order.pos());
                    buf.writeFloat(order.forward());
                    buf.writeFloat(order.sideways());
                    buf.writeFloat(order.upward());
                    buf.writeFloat(order.pitch());
                    buf.writeFloat(order.yaw());
                    buf.writeFloat(order.roll());
                    buf.writeBoolean(order.autoLevel());
                },
                buf -> new Order(BlockPos.STREAM_CODEC.decode(buf), buf.readFloat(), buf.readFloat(),
                        buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                        buf.readBoolean()));

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server to client: you are flying this core, or you have been let go of. */
    public record Taken(BlockPos pos, boolean flying) implements CustomPacketPayload {

        public static final CustomPacketPayload.Type<Taken> TYPE = new CustomPacketPayload.Type<>(
                ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID, "pilot_taken"));

        public static final StreamCodec<ByteBuf, Taken> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Taken::pos,
                ByteBufCodecs.BOOL, Taken::flying,
                Taken::new);

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Client to server: one of the four flight knobs, moved.
     *
     * <p>The number is sent as the value the captain wants rather than as "one press up", because the
     * screen is the thing that knows which way is up and the core is the thing that knows what it is
     * willing to be set to. The core clamps it and sends back what it decided - which is what the
     * screen then shows, so pressing a button that does nothing is visible as pressing a button that
     * does nothing rather than as a button that appears to work.
     */
    public record Tune(BlockPos pos, int index, double value) implements CustomPacketPayload {

        public static final CustomPacketPayload.Type<Tune> TYPE = new CustomPacketPayload.Type<>(
                ResourceLocation.fromNamespaceAndPath(ImpactDrillModule.MOD_ID, "pilot_tune"));

        public static final StreamCodec<ByteBuf, Tune> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Tune::pos,
                ByteBufCodecs.VAR_INT, Tune::index,
                ByteBufCodecs.DOUBLE, Tune::value,
                Tune::new);

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(Order.TYPE, Order.CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player
                            && player.level().getBlockEntity(payload.pos()) instanceof HullCoreBlockEntity core) {
                        core.takeOrder(player, payload);
                    }
                }));
        registrar.playToClient(Taken.TYPE, Taken.CODEC, (payload, context) ->
                context.enqueueWork(() -> takenHook.accept(payload)));
        registrar.playToServer(Tune.TYPE, Tune.CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player
                            && player.level().getBlockEntity(payload.pos()) instanceof HullCoreBlockEntity core
                            && player.distanceToSqr(SableCompat.worldCenter(player.level(), payload.pos())) <= 64.0
                            && payload.index() >= 0 && payload.index() < FlightControl.TUNE_COUNT) {
                        // only from somebody standing at it, and only to a knob that exists: the index
                        // arrives from a client, and a knob nothing knows about is not the same thing as
                        // the first one
                        core.tune(payload.index(), payload.value());
                    }
                }));
    }
}
