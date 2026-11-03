package com.deepspacedeployer.impact;

import dev.simulated_team.simulated.content.blocks.rope.RopeStrandHolderBlockEntity;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.RopeAttachment;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.RopeAttachmentPoint;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerLevelRopeManager;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerRopeStrand;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Carries Forge Energy along Simulated's ropes - the rope connector, the rope winch and the rope
 * between them need no new blocks, models or textures: this only listens to the rope network and
 * moves power across whatever is strung up.
 *
 * <p>Every few ticks both ends of every rope are visited. Each end keeps a small buffer, the two
 * buffers level out with each other - that is the part that crosses the gap, and it works whatever
 * the two ends are attached to, including two different physics structures - and then each end
 * trades with the six blocks pressed against it through the ordinary Forge Energy capability, so
 * any generator, battery or machine from any mod can sit next to a rope end and use it.
 *
 * <p>Simulated is a soft dependency: nothing here touches its classes unless it is installed, so
 * the rest of the mod keeps working without Aeronautics.
 */
@EventBusSubscriber(modid = ImpactDrillModule.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class RopePower {

    private static final boolean AVAILABLE = ModList.get().isLoaded("simulated");

    /** Buffer held at each end of a rope. */
    public static final int CAPACITY = 50_000;
    /** How much one end trades with each neighbouring block, per interval. */
    public static final int NEIGHBOUR_TRADE = 2_500;
    /** How much the two ends level out with each other, per interval. */
    public static final int LINK_TRADE = 25_000;
    /** Ticks between two passes over the rope network. */
    private static final int INTERVAL = 5;

    /** One buffer per rope end. Losing a buffer to a chunk unload only loses what it held. */
    private static final Map<BlockEntity, Buffer> BUFFERS = new WeakHashMap<>();

    private static int ticker;

    private RopePower() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (!AVAILABLE) {
            return;
        }
        ticker++;
        if (ticker % INTERVAL != 0) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (ServerLevel level : server.getAllLevels()) {
            try {
                RopeBridge.powerLevel(level);
            } catch (Throwable ignored) {
                // a physics or rope hiccup must never take the server tick down
            }
        }
    }

    private static Buffer buffer(BlockEntity holder) {
        return BUFFERS.computeIfAbsent(holder, be -> new Buffer());
    }

    /** Levels two rope ends out; this is the transfer that runs along the rope. */
    private static void equalise(Buffer first, Buffer second) {
        int difference = first.getEnergyStored() - second.getEnergyStored();
        if (Math.abs(difference) <= 1) {
            return;
        }
        int move = Math.min(LINK_TRADE, Math.abs(difference) / 2);
        if (difference > 0) {
            second.receiveEnergy(first.extractEnergy(move, false), false);
        } else {
            first.receiveEnergy(second.extractEnergy(move, false), false);
        }
    }

    /** Trades with whatever sits against each face, out of the buffer first. */
    private static void trade(Buffer buffer, ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) {
            IEnergyStorage other = level.getCapability(Capabilities.EnergyStorage.BLOCK,
                    pos.relative(side), side.getOpposite());
            if (other == null) {
                continue;
            }
            int out = Math.min(NEIGHBOUR_TRADE, buffer.getEnergyStored());
            if (out > 0) {
                int accepted = other.receiveEnergy(out, true);
                if (accepted > 0) {
                    accepted = buffer.extractEnergy(accepted, false);
                    other.receiveEnergy(accepted, false);
                }
            }
            int room = Math.min(NEIGHBOUR_TRADE, CAPACITY - buffer.getEnergyStored());
            if (room > 0) {
                int offered = other.extractEnergy(room, true);
                if (offered > 0) {
                    int taken = buffer.receiveEnergy(offered, false);
                    other.extractEnergy(taken, false);
                }
            }
        }
    }

    /** End of a rope as far as this mod is concerned: a buffer anything can fill or drain. */
    private static final class Buffer extends EnergyStorage {
        Buffer() {
            super(CAPACITY, Integer.MAX_VALUE, Integer.MAX_VALUE, 0);
        }
    }

    /**
     * Everything that names a Simulated class lives in here, so the JVM only resolves those names
     * on the path where the mod is actually installed.
     */
    private static final class RopeBridge {

        static void powerLevel(ServerLevel level) {
            ServerLevelRopeManager manager = ServerLevelRopeManager.getOrCreate(level);
            for (ServerRopeStrand strand : manager.getAllStrands()) {
                if (!strand.areAttachmentsLoaded(level)) {
                    continue;
                }
                RopeAttachment start = strand.getAttachment(RopeAttachmentPoint.START);
                RopeAttachment end = strand.getAttachment(RopeAttachmentPoint.END);
                if (start == null || end == null) {
                    continue;
                }
                // the holder marker is an interface, so the block entity itself is picked up first
                BlockPos firstPos = start.blockAttachment();
                BlockPos secondPos = end.blockAttachment();
                BlockEntity first = level.getBlockEntity(firstPos);
                BlockEntity second = level.getBlockEntity(secondPos);
                if (!(first instanceof RopeStrandHolderBlockEntity)
                        || !(second instanceof RopeStrandHolderBlockEntity)) {
                    continue;
                }
                Buffer firstBuffer = buffer(first);
                Buffer secondBuffer = buffer(second);
                equalise(firstBuffer, secondBuffer);
                trade(firstBuffer, level, firstPos);
                trade(secondBuffer, level, secondPos);
            }
        }
    }
}
