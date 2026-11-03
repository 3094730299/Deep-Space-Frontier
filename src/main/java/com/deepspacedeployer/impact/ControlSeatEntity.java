package com.deepspacedeployer.impact;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The thing a pilot sits on. Invisible, unpushable, and it takes itself away the moment its rider
 * gets off - a chair with no picture of its own, because the picture is the block underneath it.
 *
 * <p>It exists for the riding, and the riding is what the seat block cannot do on its own: a player
 * has to be a passenger of something for the game to keep them where they sat, and for the seat to
 * know who is in it. Everything else the pilot does is the block's business.
 */
public class ControlSeatEntity extends Entity {

    /** The seat block this belongs to, so the block can be found from the rider and the rider from it. */
    private BlockPos seat = BlockPos.ZERO;

    public ControlSeatEntity(EntityType<? extends ControlSeatEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public void setSeat(BlockPos pos) {
        seat = pos;
    }

    public BlockPos seat() {
        return seat;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        seat = BlockPos.of(tag.getLong("SeatPos"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putLong("SeatPos", seat.asLong());
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (level().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (getPassengers().isEmpty()) {
            player.startRiding(this);
        }
        return InteractionResult.CONSUME;
    }

    /** Nothing here can be hit, seen or shoved: it is a chair. */
    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return getPassengers().isEmpty();
    }

    /** Where the pilot sits: on the block, a shade above its top face. */
    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, net.minecraft.world.entity.EntityDimensions dimensions,
                                               float partialTick) {
        return new Vec3(0.0, 0.25, 0.0);
    }

    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel server) {
            /*
             * The chair follows its block. A block inside a physics structure is at the same local
             * coordinates however far the ship has flown, so an entity sitting at those coordinates -
             * which is what this is - stays where the ship *was*: the captain sits down, the ship
             * leaves without them, and the seat is left hanging in the air behind it. The block's own
             * world position is what the structure's pose says it is, so the chair is put there every
             * tick; the rider comes with it, because a passenger is wherever the thing they are riding
             * is.
             */
            net.minecraft.world.phys.Vec3 where = SableCompat.worldCenter(server, seat);
            if (where != null) {
                setPos(where.x, where.y - 0.75, where.z);
            }
            // a chair nobody is in is furniture: it goes away, and the block stands empty again
            if (getPassengers().isEmpty() && tickCount > 5) {
                discard();
                return;
            }
            if (tickCount % 20 == 0 && !(server.getBlockState(seat).getBlock() instanceof ControlSeatBlock)) {
                ejectPassengers();
                discard();
            }
        }
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getAddEntityPacket(
            net.minecraft.server.level.ServerEntity serverEntity) {
        return new net.minecraft.network.protocol.game.ClientboundAddEntityPacket(this, serverEntity);
    }
}
