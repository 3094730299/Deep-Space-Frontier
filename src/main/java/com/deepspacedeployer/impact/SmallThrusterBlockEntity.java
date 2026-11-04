package com.deepspacedeployer.impact;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import java.util.List;

/**
 * The thruster itself: a fixed nudge along its own axis, applied to whatever physics body it is
 * part of, with a throat that swings to aim it.
 *
 * <p>The push happens in {@code sable$physicsTick}, once per physics substep, which is the only
 * place a force is worth anything - a tick is far too coarse, and by the time a block entity's own
 * tick runs the step has already been taken. Sable hands over the body and the length of the
 * substep, and the impulse is simply the force times that length.
 *
 * <p>Both the place and the direction are in the body's own coordinates, not the world's. That is
 * how Sable wants them, and it is also the convenient way round: the thruster's direction is the
 * direction its block state says, whichever way the hull has been turned.
 *
 * <p>Once a hull core is flying this nozzle, though, this one stops pushing: the core adds the whole
 * bank up and writes the sum at the centre of mass, once, so the ship gets exactly the force and the
 * torque its own solve planned. See {@link HullCoreBlockEntity} for why. The throttle kept here is
 * then only what the flame and the goggles show.
 *
 * <p>The two aim angles are the law's, not its own: the hull core works out where the thrust needs
 * to go and this points its throat there, then pushes along the angle it actually reached. The
 * arithmetic for that is shared with the law, because two copies of it that disagreed by a sign
 * would push one way while the engine visibly pointed another.
 */
public class SmallThrusterBlockEntity extends BlockEntity
        implements BlockEntitySubLevelActor, IHaveGoggleInformation, ace.flight.api.IFCCThruster {

    /**
     * Newtons at full throttle.
     *
     * <p>Sable's bodies weigh about one unit per block and this pack's gravity is eleven, so one of
     * these lifts a little under two thousand blocks on its own: a hull of a few hundred blocks flies
     * on one thruster and manoeuvres on a handful. It is the one number to change if the flight law
     * feels weak or violent on this pack's ships.
     */
    public static final double MAX_THRUST = 20_000.0;

    /**
     * How far the throat tilts off its mount, either way: past the square, so that a thruster can be
     * pointed a little behind itself as well as in front of it.
     *
     * <p>135 degrees reaches every direction except the 90-degree cone directly behind the mount, so
     * any thruster bolted any way round can be pointed at the sky - which is what makes the mounting
     * stop mattering. What it costs is in {@link FlightControl#efficiency}: 55% at the square, and
     * under a quarter of the rated thrust once the throat is swung right round to reverse. The spin
     * about the mount is not limited at all: a turret turns all the way round.
     */
    public static final double GIMBAL_LIMIT = Math.toRadians(180.0);

    /** Below this the nozzle is treated as off, so the lit state does not flicker. */
    public static final double FIRING_THRESHOLD = 0.06;

    /** The throttle a hull core last asked for. */
    private double throttle;
    /** True while a hull core is flying this thruster, which overrides the redstone. */
    private boolean commanded;
    /** Redstone level when nobody is in charge. */
    private int signal;
    /** The core this is wired to, so the connector can cut the wire from this end too. */
    private BlockPos commander;
    /** Where the throat is aimed, in radians, as the law asked. */
    private double aimYaw;
    private double aimPitch;
    /** What the client was last told, and what it held before that, so it can interpolate. */
    private double syncedYaw;
    private double syncedPitch;
    private double previousYaw;
    private double previousPitch;
    private int sinceSync;
    /**
     * The flight computer this is wired to, if it is wired to one, as an offset so that a ship which
     * has been assembled and moved somewhere else still knows where its computer is.
     *
     * <p>This is the pack's other flight controller's own link, not ours: this thruster answers
     * {@code ace.flight.api.IFCCThruster}, which is what its tool gun and its flight computers look for
     * when they want something to push with. Wiring a thruster to one of those computers makes that
     * computer fly it - with its own allocator, its own loops and its own screens - and this thruster's
     * part is only to point its throat where it is told and push with the force it was given.
     */
    private BlockPos linkedComputer;
    /** The force that computer last asked this nozzle to make, in the hull's frame, in newtons. */
    private double[] computerForce;

    public SmallThrusterBlockEntity(BlockPos pos, BlockState state) {
        super(ImpactDrillRegistry.SMALL_THRUSTER_BE.get(), pos, state);
    }

    /**
     * Which way round the throat tilts, given the way the nozzle is pointed.
     *
     * <p>The model tilts about its own sideways axis, so which axis that is out in the world depends
     * on which way the nozzle was turned: the same axis that runs north-south for a nozzle pointing
     * up runs east-west once the nozzle has been turned onto its side.
     */
    public static Vector3d hingeFor(Direction facing) {
        return switch (facing) {
            case EAST -> new Vector3d(0.0, 0.0, 1.0);
            case WEST -> new Vector3d(0.0, 0.0, -1.0);
            default -> new Vector3d(1.0, 0.0, 0.0);
        };
    }

    /** How far this thruster's throat can swing. A fixed nozzle answers nought. */
    public double gimbalLimit() {
        return GIMBAL_LIMIT;
    }


    public double throttle() {
        return throttle;
    }

    public boolean isCommanded() {
        return commanded;
    }

    /** Where the throat is aimed now, for the renderer on this side and the one on the client. */
    public double aimYaw(float partialTick) {
        return previousYaw + (aimYaw - previousYaw) * partialTick;
    }

    public double aimPitch(float partialTick) {
        return previousPitch + (aimPitch - previousPitch) * partialTick;
    }

    /** The throat's own direction with the aim it has now, in the body's frame. */
    public Vector3d aimedDirection(Direction facing, Vector3d dest) {
        Vector3d mount = new Vector3d(-facing.getStepX(), -facing.getStepY(), -facing.getStepZ());
        return FlightControl.aimOf(mount, hingeFor(facing), aimYaw, aimPitch, dest);
    }

    public void setSignal(int level) {
        signal = Mth.clamp(level, 0, 15);
    }

    /** Called by the hull core every step: this is the thruster's flying order. */
    public void command(double power, double yaw, double pitch) {
        commanded = true;
        throttle = Mth.clamp(power, 0.0, 1.0);
        aimYaw = yaw;
        aimPitch = pitch;
    }

    /** Called by the hull core when it lets go, so the redstone can have it back. */
    public void release() {
        commanded = false;
        throttle = 0.0;
        aimYaw = 0.0;
        aimPitch = 0.0;
    }

    /** The redstone reading while no core is in charge, as a throttle. */
    public double redstoneThrottle() {
        return signal / 15.0;
    }

    /** What the nozzle is actually doing right now, from either pilot. */
    public double effectiveThrottle() {
        return commanded ? throttle : redstoneThrottle();
    }

    /**
     * How much of its rating this nozzle still makes with the throat where it is aimed now.
     *
     * <p>Shown on the goggles because it is invisible otherwise: a throat swung to its hinge is
     * fifteen per cent down on a hull that is being held up by exactly the force the core asked for,
     * and a captain trying to work out why the ship sits low can do nothing with that number unless
     * somebody tells them it exists.
     */
    public double outputFraction() {
        Direction facing = getBlockState().getValue(SmallThrusterBlock.FACING);
        Vector3d mount = new Vector3d(-facing.getStepX(), -facing.getStepY(), -facing.getStepZ());
        return FlightControl.efficiency(mount, aimedDirection(facing, new Vector3d()));
    }

    /** Once a tick, on the server: read the redstone and tell the client where the throat is aimed. */
    public void tick() {
        if (level == null || level.isClientSide) {
            return;
        }
        setSignal(level.getBestNeighborSignal(worldPosition));
        // the client draws the throat where it was last told to, so it has to be told often enough
        // to look like one movement rather than a series of jumps - but not so often that a hull
        // with thirty nozzles spends its tick talking
        sinceSync++;
        if (sinceSync >= 2
                && (Math.abs(aimYaw - syncedYaw) > 0.004 || Math.abs(aimPitch - syncedPitch) > 0.004)) {
            sinceSync = 0;
            syncedYaw = aimYaw;
            syncedPitch = aimPitch;
            syncToClient();
        }
    }

    private void syncToClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
    }

    @Override
    public void sable$physicsTick(ServerSubLevel subLevel, RigidBodyHandle handle, double timeStep) {
        if (commanded) {
            // The hull core has already added this nozzle up with the rest of the bank and written the
            // sum at the ship's centre of mass. Pushing again from here would count the bank twice: the
            // ship would fly on twice the force it was promised, and this block's own arm would lay a
            // second turning moment on top of the one the core worked out. A nozzle nobody is flying
            // still pushes for itself.
            return;
        }
        if (computerForce != null) {
            /*
             * A flight computer of the pack's other controller is flying this nozzle, and it has said
             * exactly what force to make - in this hull's own frame, in newtons, at this block. So that
             * is what is pushed: no efficiency, no aiming guess, no arithmetic of ours in the way at
             * all. The force is the whole of it, because its allocator already worked out what this
             * nozzle can do (its cone, its rating) and asked for an amount inside both - and if that
             * amount cannot be made, the difference is the allocator's to answer for and not this
             * block's to hide.
             */
            if (!handle.isValid()) {
                return;
            }
            Vector3d asked = new Vector3d(computerForce[0], computerForce[1], computerForce[2]);
            if (!Double.isFinite(asked.x) || !Double.isFinite(asked.y) || !Double.isFinite(asked.z)
                    || !Double.isFinite(timeStep)) {
                return;
            }
            Vector3d where = new Vector3d(
                    worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
            handle.applyImpulseAtPoint(where, asked.mul(timeStep, new Vector3d()));
            return;
        }
        double power = effectiveThrottle();
        if (power <= 1.0e-4 || !handle.isValid()) {
            return;
        }
        Direction nozzle = getBlockState().getValue(SmallThrusterBlock.FACING);
        Vector3d push = aimedDirection(nozzle, new Vector3d());
        // The last line of defence. A force that is not a number is worse than no force at all: the
        // engine writes it into the body and it stays there, leaving a ship that will not answer its
        // controls again. Nothing that is not a number gets past here.
        if (!Double.isFinite(push.x) || !Double.isFinite(push.y) || !Double.isFinite(push.z)
                || !Double.isFinite(power)) {
            return;
        }
        // A throat swung off its mount makes less thrust, and the loss is the square of the cosine of
        // the swing - the same number the hull core's allocator plans against. If only one of the two
        // had it, the core would promise the hull a force the engine cannot deliver and the shortfall
        // would read as a mystery on the goggle readout.
        Vector3d mount = new Vector3d(-nozzle.getStepX(), -nozzle.getStepY(), -nozzle.getStepZ());
        double efficiency = FlightControl.efficiency(mount, push);
        push.mul(MAX_THRUST * power * efficiency * timeStep);
        Vector3d where = new Vector3d(
                worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
        handle.applyImpulseAtPoint(where, push);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.translatable("block.impact_drill.small_thruster").withStyle(ChatFormatting.WHITE));
        tooltip.add(Component.translatable("deepspacedeployer.goggles.thrust", (long) MAX_THRUST)
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("deepspacedeployer.goggles.gimbal",
                        String.format(java.util.Locale.ROOT, "%.1f", Math.toDegrees(GIMBAL_LIMIT)),
                        String.format(java.util.Locale.ROOT, "%.1f", Math.toDegrees(aimYaw)),
                        String.format(java.util.Locale.ROOT, "%.1f", Math.toDegrees(aimPitch)))
                .withStyle(ChatFormatting.GRAY));
        double output = outputFraction();
        if (output < 0.999) {
            tooltip.add(Component.translatable("deepspacedeployer.goggles.output",
                            String.format(java.util.Locale.ROOT, "%.1f", output * 100.0),
                            Math.round(MAX_THRUST * output))
                    .withStyle(ChatFormatting.GOLD));
        }
        if (commander == null) {
            tooltip.add(Component.translatable("deepspacedeployer.goggles.thrust_free").withStyle(ChatFormatting.GRAY));
        } else if (commanded) {
            tooltip.add(Component.translatable("deepspacedeployer.goggles.thrust_driven",
                            String.format(java.util.Locale.ROOT, "%.1f", throttle * 100.0))
                    .withStyle(ChatFormatting.GREEN));
        } else {
            tooltip.add(Component.translatable("deepspacedeployer.goggles.thrust_idle").withStyle(ChatFormatting.GOLD));
        }
        return true;
    }

    /** Which core is flying this, or null when it answers to its own redstone. */
    public BlockPos commander() {
        return commander;
    }

    // ------------------------------------------------------------------ the pack's flight control

    /*
     * The nine things the pack's other flight controller needs to know about a thruster, and the one
     * thing it needs to be able to do to it.
     *
     * This is the whole of the integration: with these implemented, its tool gun will wire this
     * thruster to one of its flight computers, and that computer will fly it - its own allocator
     * deciding what force each nozzle should make, its own loops deciding what the ship should be
     * doing, and its own screens for a captain to tune. Nothing of its code is copied and nothing of
     * ours is thrown away: this thruster simply answers the questions a thruster is asked.
     *
     * The one that matters is setFCCAllocatedForce: the force is in the hull's own frame, in newtons,
     * and what this does with it is point the throat along it and push with exactly that much - so the
     * computer's arithmetic and what the ship feels are one and the same thing.
     */

    @Override
    public void setFCCLinked(BlockPos computerPos, BlockPos thrusterPos) {
        // stored as an offset, so that a ship which is assembled or picked up and put down elsewhere
        // still knows where its computer ended up
        linkedComputer = computerPos == null ? null : computerPos.subtract(worldPosition);
        setChanged();
    }

    @Override
    public void clearFCCLinked() {
        linkedComputer = null;
        computerForce = null;
        setChanged();
    }

    @Override
    public boolean isFCCLinked() {
        return linkedComputer != null;
    }

    @Override
    public BlockPos getFCCLinkedComputerPos() {
        return linkedComputer == null ? null : worldPosition.offset(linkedComputer);
    }

    @Override
    public Direction getFCCNozzleDir() {
        // the way the flame leaves, which is what the block state's FACING says; the push is the other
        // way, and the interface's own default turns this into that
        return getBlockState().getValue(SmallThrusterBlock.FACING);
    }

    @Override
    public float getFCCMaxThrust() {
        return (float) MAX_THRUST;
    }

    @Override
    public float getFCCHalfAngleDeg() {
        // a hundred and eighty: this throat can be swung anywhere at all, so there is no direction it
        // cannot push in and the computer is free to ask it for whatever it likes
        return (float) Math.toDegrees(GIMBAL_LIMIT);
    }

    @Override
    public float[] getFCCThrustCenterOffset() {
        // the push lands at the block's own centre, which is where this thruster has always pushed from
        return new float[]{0.0f, 0.0f, 0.0f};
    }

    @Override
    public boolean isFCCActive() {
        return !isRemoved();
    }

    @Override
    public void setFCCAllocatedForce(double[] force) {
        if (force == null || force.length < 3
                || !Double.isFinite(force[0]) || !Double.isFinite(force[1]) || !Double.isFinite(force[2])) {
            computerForce = null;
            return;
        }
        computerForce = new double[]{force[0], force[1], force[2]};
        double size = Math.sqrt(force[0] * force[0] + force[1] * force[1] + force[2] * force[2]);
        throttle = Math.min(1.0, size / MAX_THRUST);
        if (size > 1.0e-9) {
            aimAt(force[0] / size, force[1] / size, force[2] / size);
        }
    }

    @Override
    public void setFCCThrottle(float power) {
        // the interface's other way of driving a thruster: a throttle with no direction, which for a
        // nozzle that can be swung anywhere means pushing straight out of its mount
        computerForce = null;
        throttle = Math.max(0.0, Math.min(1.0, power));
        aimYaw = 0.0;
        aimPitch = 0.0;
    }

    /**
     * Points the throat along a direction, which is the computer's aiming done backwards.
     *
     * <p>The law builds a direction out of two angles: the throat is tilted off its mount about the
     * hinge, and then the whole thing is turned about the mount. Inverting that is a matter of the
     * same two angles read off the direction - how far it is off the mount is the tilt, and where it
     * sits around the mount is the turn - which is what this does, with the same conventions as
     * {@link FlightControl#aimOf} so that the drawn throat and the real push cannot disagree.
     */
    private void aimAt(double x, double y, double z) {
        Direction facing = getBlockState().getValue(SmallThrusterBlock.FACING);
        Vector3d mount = new Vector3d(-facing.getStepX(), -facing.getStepY(), -facing.getStepZ());
        Vector3d hinge = hingeFor(facing);
        Vector3d wanted = new Vector3d(x, y, z);
        double along = wanted.dot(mount);
        Vector3d across = new Vector3d(hinge).cross(mount);
        if (across.lengthSquared() < 1.0e-12) {
            return;
        }
        across.normalize();
        double tilt = Math.atan2(wanted.dot(across), along);
        Vector3d landed = new Vector3d(mount).mul(Math.cos(tilt)).fma(Math.sin(tilt), across);
        Vector3d around = new Vector3d(mount).cross(landed);
        if (around.lengthSquared() < 1.0e-12) {
            aimPitch = tilt;
            return;
        }
        around.normalize();
        aimPitch = tilt;
        aimYaw = Math.atan2(wanted.dot(around), wanted.dot(landed));
    }

    public void setCommander(BlockPos core) {
        commander = core;
        setChanged();
    }

    /** The whole structure has been moved by this much, so the note of which core flies this does too. */
    public void shiftedBy(BlockPos shift) {
        if (commander != null && !shift.equals(BlockPos.ZERO)) {
            commander = commander.offset(shift);
            setChanged();
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putDouble("Throttle", throttle);
        tag.putBoolean("Commanded", commanded);
        tag.putInt("Signal", signal);
        tag.putDouble("AimYaw", aimYaw);
        tag.putDouble("AimPitch", aimPitch);
        if (commander != null) {
            tag.putLong("Commander", commander.asLong());
        }
        if (linkedComputer != null) {
            tag.putLong("FCCComputer", linkedComputer.asLong());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("AimYaw") && level != null && level.isClientSide) {
            // a sync packet: keep the last aim so the throat can be interpolated between them,
            // which is what makes a hinge sweep rather than step
            previousYaw = aimYaw;
            previousPitch = aimPitch;
            aimYaw = tag.getDouble("AimYaw");
            aimPitch = tag.getDouble("AimPitch");
        } else {
            aimYaw = tag.getDouble("AimYaw");
            aimPitch = tag.getDouble("AimPitch");
            previousYaw = aimYaw;
            previousPitch = aimPitch;
        }
        throttle = tag.getDouble("Throttle");
        commanded = tag.getBoolean("Commanded");
        signal = tag.getInt("Signal");
        commander = tag.contains("Commander") ? BlockPos.of(tag.getLong("Commander")) : null;
        linkedComputer = tag.contains("FCCComputer") ? BlockPos.of(tag.getLong("FCCComputer")) : null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("AimYaw", aimYaw);
        tag.putDouble("AimPitch", aimPitch);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
