package com.deepspacedeployer.impact;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.UUID;

/**
 * A pilot's chair, and which console it is wired to.
 *
 * <p>The chair does no flying. What it does is say who is sitting in it and which hull core is
 * within reach, and the core does the rest - the same pilot path a hand on the console would use,
 * because "who is flying and what are their hands doing" is one question however it is asked.
 *
 * <p>The console is looked up at the moment somebody sits down and kept from then on, so a chair in
 * a cockpit keeps the console it was sat in front of even after the ship has been flown a mile.
 */
public class ControlSeatBlockEntity extends BlockEntity {

    /** How far the chair will look for a console to fly, in blocks. */
    private static final double REACH = 16.0;

    private UUID pilot;
    private BlockPos core;

    public ControlSeatBlockEntity(BlockPos pos, BlockState state) {
        super(ImpactDrillRegistry.CONTROL_SEAT_BE.get(), pos, state);
    }

    public UUID pilot() {
        return pilot;
    }

    /** The console this chair is wired to, or null. Read by the client to know where orders go. */
    public BlockPos core() {
        return core;
    }

    /** Called when a player sits down: takes the chair, and reminds them if it is not wired yet. */
    public void sit(Player player) {
        pilot = player.getUUID();
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
        if (core == null) {
            player.displayClientMessage(
                    net.minecraft.network.chat.Component.translatable("deepspacedeployer.seat.no_core")
                            .withStyle(net.minecraft.ChatFormatting.RED), false);
        }
    }

    /** Cuts the chair loose from its console. */
    public void setCore(BlockPos next) {
        core = next;
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
    }

    /**
     * Wires a chair to a console, the way the connector wires a thruster to one.
     *
     * <p>The chair keeps the console rather than the console keeping the chair, because it is the
     * chair that will be asked where a pilot's orders go. The checks are the ones a wire deserves: a
     * console that is not there, a chair that is not there, and a reach a cable could not span.
     */
    public static boolean wire(net.minecraft.world.level.Level level, BlockPos corePos, BlockPos seatPos,
                               Player player) {
        if (!(level.getBlockEntity(seatPos) instanceof ControlSeatBlockEntity seat)
                || !(level.getBlockEntity(corePos) instanceof HullCoreBlockEntity)) {
            player.displayClientMessage(
                    net.minecraft.network.chat.Component.translatable("deepspacedeployer.connector.gone"), true);
            return false;
        }
        if (seatPos.distSqr(corePos) > HullCoreBlockEntity.MAX_LENGTH * HullCoreBlockEntity.MAX_LENGTH) {
            player.displayClientMessage(
                    net.minecraft.network.chat.Component.translatable("deepspacedeployer.connector.too_far"), true);
            return false;
        }
        seat.setCore(corePos);
        return true;
    }

    /** Called when the pilot gets up, or when the chair is broken. */
    public void stand() {
        pilot = null;
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
    }

    /**
     * The nearest armed console within reach.
     *
     * <p>Nearest and armed, rather than nearest: a chair in a hangar full of unfinished ships should
     * find the one with lights on, and a console that has been stood down is not the one the pilot
     * across the room is about to fly.
     */
    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (pilot != null) {
            tag.putUUID("Pilot", pilot);
        }
        if (core != null) {
            tag.putLong("Core", core.asLong());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        pilot = tag.hasUUID("Pilot") ? tag.getUUID("Pilot") : null;
        core = tag.contains("Core") ? BlockPos.of(tag.getLong("Core")) : null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (core != null) {
            tag.putLong("Core", core.asLong());
        }
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
