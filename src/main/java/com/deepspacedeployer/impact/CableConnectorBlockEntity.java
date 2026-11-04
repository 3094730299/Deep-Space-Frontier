package com.deepspacedeployer.impact;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * A cable end's buffer and its half of the link.
 *
 * <p>Power moves in two steps, every tick: this end trades with the six blocks around it through
 * the ordinary Forge Energy capability, so any generator, battery or machine from any mod can sit
 * against it; and every {@link #EQUALISE_INTERVAL} ticks the two cable ends level their buffers
 * out with each other. That is what carries the power across a gap - the two ends do not have to
 * be in the same level space, or even in the same physics structure.
 */
public class CableConnectorBlockEntity extends BlockEntity {

    /** Buffer held at each end of a cable. */
    public static final int CAPACITY = 50_000;
    /** How much one end trades with a neighbouring block per tick. */
    public static final int NEIGHBOUR_RATE = 1_000;
    /** How much the two ends level out with each other per step. */
    public static final int LINK_RATE = 20_000;
    /** Longest a cable is allowed to reach, in blocks. */
    public static final double MAX_LENGTH = 48.0;

    private static final int EQUALISE_INTERVAL = 10;
    private static final int SYNC_INTERVAL = 5;

    /** Buffer that can be filled or drained whole, so pipes and machines are not rate limited. */
    private static final class Buffer extends EnergyStorage {
        Buffer() {
            super(CAPACITY, Integer.MAX_VALUE, Integer.MAX_VALUE, 0);
        }

        void setStored(int amount) {
            this.energy = Math.max(0, Math.min(CAPACITY, amount));
        }
    }

    private final Buffer energy = new Buffer();

    private BlockPos partner;
    /** Far end's centre in this block's own frame, which is the frame the renderer draws in. */
    private float deltaX;
    private float deltaY;
    private float deltaZ;
    private float previousDeltaX;
    private float previousDeltaY;
    private float previousDeltaZ;
    private boolean linked;
    private int ticker;

    public CableConnectorBlockEntity(BlockPos pos, BlockState state) {
        super(ImpactDrillRegistry.CABLE_CONNECTOR_BE.get(), pos, state);
    }

    public IEnergyStorage getEnergy() {
        return energy;
    }

    public boolean hasPartner() {
        return partner != null;
    }

    public boolean isLinked() {
        return linked;
    }

    public BlockPos getPartner() {
        return partner;
    }

    public float deltaX(float partialTick) {
        return previousDeltaX + (deltaX - previousDeltaX) * partialTick;
    }

    public float deltaY(float partialTick) {
        return previousDeltaY + (deltaY - previousDeltaY) * partialTick;
    }

    public float deltaZ(float partialTick) {
        return previousDeltaZ + (deltaZ - previousDeltaZ) * partialTick;
    }

    /** Ties two free connectors together, if they are close enough to be worth a cable. */
    public static boolean link(net.minecraft.world.level.Level level, BlockPos first, BlockPos second,
                               net.minecraft.world.entity.player.Player player) {
        if (first.equals(second)) {
            return false;
        }
        if (!(level.getBlockEntity(first) instanceof CableConnectorBlockEntity a)
                || !(level.getBlockEntity(second) instanceof CableConnectorBlockEntity b)) {
            return false;
        }
        if (a.hasPartner() || b.hasPartner()) {
            return false;
        }
        double distance = SableCompat.worldCenter(level, first).distanceTo(SableCompat.worldCenter(level, second));
        if (distance > MAX_LENGTH) {
            if (player != null) {
                player.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("deepspacedeployer.cable.too_far",
                                (int) MAX_LENGTH), true);
            }
            return false;
        }
        a.partner = second;
        b.partner = first;
        a.refreshFrame();
        b.refreshFrame();
        a.setChanged();
        b.setChanged();
        return true;
    }

    /** Cuts the cable: both ends forget each other. */
    public void unlink() {
        BlockPos other = partner;
        partner = null;
        linked = false;
        setChanged();
        syncToClient();
        if (other != null && level != null && !level.isClientSide
                && level.getBlockEntity(other) instanceof CableConnectorBlockEntity far
                && worldPosition.equals(far.partner)) {
            far.partner = null;
            far.linked = false;
            far.setChanged();
            far.syncToClient();
        }
    }

    /** The other end, or null when it is missing or its chunk is not loaded. */
    private CableConnectorBlockEntity partnerEntity() {
        if (partner == null || level == null || !level.isLoaded(partner)) {
            return null;
        }
        return level.getBlockEntity(partner) instanceof CableConnectorBlockEntity other ? other : null;
    }

    public void tick() {
        if (level == null || level.isClientSide) {
            return;
        }
        ticker++;
        shareWithNeighbours();
        if (ticker % EQUALISE_INTERVAL == 0) {
            equalise();
            validate();
        }
        if (ticker % SYNC_INTERVAL == 0) {
            refreshFrame();
        }
    }

    /** Trades energy with whatever sits against each face, out of the buffer first. */
    private void shareWithNeighbours() {
        for (Direction side : Direction.values()) {
            BlockPos adjacent = worldPosition.relative(side);
            IEnergyStorage other = level.getCapability(Capabilities.EnergyStorage.BLOCK, adjacent, side.getOpposite());
            if (other == null) {
                continue;
            }
            int out = Math.min(NEIGHBOUR_RATE, energy.getEnergyStored());
            if (out > 0) {
                int accepted = other.receiveEnergy(out, true);
                if (accepted > 0) {
                    accepted = energy.extractEnergy(accepted, false);
                    other.receiveEnergy(accepted, false);
                }
            }
            int room = Math.min(NEIGHBOUR_RATE, CAPACITY - energy.getEnergyStored());
            if (room > 0) {
                int offered = other.extractEnergy(room, true);
                if (offered > 0) {
                    int taken = energy.receiveEnergy(offered, false);
                    other.extractEnergy(taken, false);
                }
            }
        }
    }

    /** Levels the two ends out, which is the transfer that actually crosses the gap. */
    private void equalise() {
        CableConnectorBlockEntity far = partnerEntity();
        if (far == null) {
            return;
        }
        int difference = energy.getEnergyStored() - far.energy.getEnergyStored();
        if (Math.abs(difference) <= 1) {
            return;
        }
        int move = Math.min(LINK_RATE, Math.abs(difference) / 2);
        if (difference > 0) {
            far.energy.receiveEnergy(energy.extractEnergy(move, false), false);
        } else {
            energy.receiveEnergy(far.energy.extractEnergy(move, false), false);
        }
    }

    /** Drops the link when the far end is gone or the two have drifted out of range. */
    private void validate() {
        if (partner == null) {
            return;
        }
        double distance = SableCompat.worldCenter(level, worldPosition)
                .distanceTo(SableCompat.worldCenter(level, partner));
        if (distance > MAX_LENGTH) {
            unlink();
            return;
        }
        if (!level.isLoaded(partner)) {
            // an unloaded chunk is not a missing connector: the machine comes back with its chunk
            return;
        }
        CableConnectorBlockEntity far = partnerEntity();
        if (far == null || !worldPosition.equals(far.partner)) {
            unlink();
        }
    }

    /** Recomputes where the far end is, in this block's own frame, and tells the client. */
    private void refreshFrame() {
        if (partner == null) {
            if (linked) {
                linked = false;
                syncToClient();
            }
            return;
        }
        Vec3 offset = SableCompat.toLocalOffset(level, worldPosition, SableCompat.worldCenter(level, partner));
        float nx = (float) offset.x;
        float ny = (float) offset.y;
        float nz = (float) offset.z;
        if (!linked || Math.abs(nx - deltaX) + Math.abs(ny - deltaY) + Math.abs(nz - deltaZ) > 0.002f) {
            deltaX = nx;
            deltaY = ny;
            deltaZ = nz;
            linked = true;
            syncToClient();
        }
    }

    private void syncToClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Energy", energy.getEnergyStored());
        if (partner != null) {
            tag.putLong("Partner", partner.asLong());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Energy")) {
            energy.setStored(tag.getInt("Energy"));
        }
        if (tag.contains("Partner")) {
            partner = BlockPos.of(tag.getLong("Partner"));
        }
        if (tag.contains("DX")) {
            // a sync packet: keep the last frame so the strand can be interpolated between them
            previousDeltaX = deltaX;
            previousDeltaY = deltaY;
            previousDeltaZ = deltaZ;
            deltaX = tag.getFloat("DX");
            deltaY = tag.getFloat("DY");
            deltaZ = tag.getFloat("DZ");
            linked = tag.getBoolean("Linked");
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("DX", deltaX);
        tag.putFloat("DY", deltaY);
        tag.putFloat("DZ", deltaZ);
        tag.putBoolean("Linked", linked);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void setRemoved() {
        if (level != null && !level.isClientSide) {
            // the block is gone, so the other end must not keep pointing at this hole
            unlink();
        }
        super.setRemoved();
    }
}
