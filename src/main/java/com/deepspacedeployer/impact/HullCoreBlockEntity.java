package com.deepspacedeployer.impact;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * The hull core: it reads the physics body it is part of and flies the thrusters wired to it.
 *
 * <p>Wiring is the neutrino connector's job; what it leaves behind is a list of thruster positions,
 * and that list is the whole of the core's authority. Anything on it gets an order every physics
 * substep, anything off it is left to its own redstone.
 *
 * <p>Two clocks. Once a tick the core measures gravity, which it can only do honestly while its
 * thrusters are doing exactly what they were told - so it watches how far short they fell and keeps
 * quiet when they are saturated. Many times a tick, once per physics substep, it reads the body,
 * works out what it wants, and shares that out.
 */
public class HullCoreBlockEntity extends BlockEntity
        implements BlockEntitySubLevelActor, IHaveGoggleInformation {

    /** Most thrusters one core will fly. A hull with more nozzles than this wants two cores. */
    public static final int MAX_THRUSTERS = 32;
    /** How far from the core a thruster may be wired, in blocks. */
    public static final double MAX_LENGTH = 64.0;

    private static final Vector3d WORLD_UP = new Vector3d(0.0, 1.0, 0.0);
    private static final Vector3d WORLD_EAST = new Vector3d(1.0, 0.0, 0.0);
    private static final Vector3d WORLD_SOUTH = new Vector3d(0.0, 0.0, 1.0);
    /** Which way the nose points in the body's own frame. */
    private static final Vector3d FORWARD = new Vector3d(0.0, 0.0, -1.0);
    /**
     * How much of the physics data's gravity the feed-forward cancels.
     *
     * <p>The pack's own flight controller cancels ninety-nine hundredths of it and leaves the rest,
     * which is how a hull under its care settles onto whatever it is resting on instead of climbing
     * forever if the number is a shade too big. Nothing here needs that caution - the integral takes
     * out whatever the feed-forward gets wrong either way - so this one cancels the lot.
     */
    private static final double GRAVITY_FORWARD = 1.0;

    /**
     * Reads what the engine will apply as gravity, so the feed-forward starts near the truth instead
     * of at a guess. What is left over after it is wrong is the integral's to find.
     */
    private void readGravity(ServerSubLevel subLevel) {
        try {
            double magnitude = Math.abs(
                    dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData
                            .getGravity(subLevel.getLevel()).y) * GRAVITY_FORWARD;
            if (magnitude > 0.01 && magnitude < 40.0) {
                control.state().gravity = magnitude;
            }
        } catch (Throwable ignored) {
            // an engine that does not answer here leaves the measurement to find it instead
        }
    }
    /** How far short of its orders the core tolerates before it stops trusting its gravity reading. */
    private static final double GRAVITY_TRUST = 0.2;
    private static final int WIRE_REFRESH_INTERVAL = 5;
    private static final int LINK_CHECK_INTERVAL = 20;
    /** Ticks between the lines the core writes about itself while it is flying. */
    private static final int STATE_LOG_INTERVAL = 100;

    /** The thrusters wired to this core. */
    private final List<BlockPos> thrusters = new ArrayList<>();
    /** Where each wire ends, in this block's own frame, as three floats apiece - for the renderer. */
    private float[] wires = new float[0];

    private final FlightControl control = new FlightControl();
    private final Vector3d velocityNow = new Vector3d();
    private final Vector3d velocityLast = new Vector3d();
    private final Vector3d readLinear = new Vector3d();
    private final Vector3d readAngular = new Vector3d();
    /** The last effort the server sent, so a client can colour the beams without any physics. */
    private float syncedEffort;

    /** Whether the core is flying the ship. */
    private boolean enabled;
    /** The point in the world the hull is being held at, and the way its nose was pointing then. */
    private final Vector3d anchor = new Vector3d();
    private final Vector3d facing = new Vector3d(0.0, 0.0, -1.0);
    /** Really whether a point has been taken yet, kept only so the anchor is taken once. */
    private boolean haveTarget;
    /** Whether the point being held is following the hull, because the hull is still moving fast. */
    private boolean anchorWasFollowing;
    private long lastGravityTick;
    private boolean lastGravityValid;
    private int ticker;
    /**
     * True once a physics body has handed this core a step. A core standing in the world is never
     * flown by anything, and the difference between that and a core that is merely not armed is
     * worth being able to see, because the two look identical from the outside.
     */
    private boolean inPhysics;
    /** Only one shout about a hull whose numbers have gone, however many steps it goes on for. */
    private boolean warnedAboutBody;

    /**
     * The player at the controls, when there is one, and how long their hands have been quiet.
     *
     * <p>A pilot is taken on when the core is armed in star-ship mode and lets go when it is stood
     * down. The silence is counted rather than the orders being trusted to keep coming: a client that
     * is closed, crashed or simply stops sending mid-turn leaves a ship turning for ever otherwise,
     * and twenty ticks of quiet is longer than any packet loss and shorter than a ship can be left.
     */
    private UUID pilot;
    private String pilotName;
    private int handsQuiet = PILOT_SILENCE;

    private static final int PILOT_SILENCE = 20;
    /** How far from the console a pilot's orders are still accepted, in blocks. */
    private static final double PILOT_REACH = 16.0;

    // ------------------------------------------------------------------ the self test

    /*
     * The scripted self test, and the verdict that comes out of it.
     *
     * This is the part of the pack's other flight controller that was most worth having: instead of a
     * captain reporting that the ship "does not hold still" - which has a dozen causes and no numbers -
     * the core kicks its own hull and then says, in as many words, whether the spin died, whether
     * anything moved the hull afterwards, and whether the ship sat on its point. The kick is a
     * calibrated angular impulse about the hull's own up, one radian per second of it, and the
     * thresholds are that controller's own so that its results and ours can be read side by side:
     *
     *   DAMPING PASS     |omega| below 0.05 rad/s, one second after the kick
     *   UNTOUCHED PASS   less than half a degree of turning after the spin died, for two seconds
     *   POS HOLD PASS    distance from the held point below a quarter of a block, held for two seconds
     *
     * The kick is asked for on the server thread and taken up on the physics thread, which is the only
     * thread allowed to write an impulse into the body; what comes back is lines of text in a queue
     * that the server thread says out loud on its next tick. A test that never passes gives up after a
     * few seconds and says which of the three it was still waiting for, with the numbers it was seeing -
     * a FAIL that says where, rather than a PASS that never arrives.
     */
    /** Asked for from the server thread, taken up on the physics thread. */
    private volatile boolean pendingSelfTest;
    /** Physics substeps since this core started flying, and since the self test kicked. */
    private long frames;
    private long kickFrame = -1;
    /** How long the last substep was, for reporting seconds rather than frame counts. */
    private double lastTimeStep = 0.025;
    /** How long each verdict has been satisfied for, in substeps. */
    private int untouchedOkFrames;
    private int placeOkFrames;
    /** Which verdicts this run has already reported. */
    private boolean saidDamping;
    private boolean saidUntouched;
    private boolean saidPlace;
    /** The attitude the hull was in when the test began, and where it ended up after the kick died. */
    private final org.joml.Quaterniond kickedFrom = new org.joml.Quaterniond();
    private final org.joml.Quaterniond heldAttitude = new org.joml.Quaterniond();
    private final org.joml.Quaterniond lastOrientation = new org.joml.Quaterniond();
    private boolean haveKickAttitude;
    private double kickedThrough;
    private final Vector3d scratchAttitude = new Vector3d();
    /** Lines waiting for the server thread to say out loud. */
    private final java.util.concurrent.ConcurrentLinkedQueue<Component> selftestLines =
            new java.util.concurrent.ConcurrentLinkedQueue<>();

    /** The kick, in radians per second of spin about the hull's own up axis. */
    private static final double KICK_OMEGA = 1.0;
    /** The spin that counts as having been stopped, and how long it is given to settle. */
    private static final double DAMPING_PASS = 0.05;
    private static final double DAMPING_SECONDS = 1.0;
    /** How much the law may still be turning the hull, in degrees, for how long. */
    private static final double ATTITUDE_PASS_DEGREES = 0.5;
    private static final double HOLD_SECONDS = 2.0;
    /** How far off the held point still counts as holding it, in blocks. */
    private static final double PLACE_PASS = 0.25;
    /** How long the whole test is given before it says what it is still waiting for. */
    private static final double GIVE_UP_SECONDS = 8.0;

    public HullCoreBlockEntity(BlockPos pos, BlockState state) {
        super(ImpactDrillRegistry.HULL_CORE_BE.get(), pos, state);
    }

    /**
     * A console from a world saved before the desk was placed as three cells gets its two ends here,
     * the first time its chunk is read: an old console is then as ordinary to aim at, click and mine
     * as a new one. Where the world has no room for them - a console in a one cell hole - nothing is
     * put down, and it stays the single cell it always was.
     */
    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            HullCoreBlock.putEnds(level, worldPosition, getBlockState());
        }
    }

    public List<BlockPos> thrusters() {
        return thrusters;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** How full the thrusters are running, for the wire colour and the readout. */
    public double effort() {
        return control.saturation();
    }

    /** The same number on a client, which has no physics of its own to measure. */
    public float syncedEffort() {
        return syncedEffort;
    }

    /** The wires as the client sees them: three floats per thruster, offsets in this block's frame. */
    public float[] wires() {
        return wires;
    }

    // ------------------------------------------------------------------ wiring

    /**
     * Ties one thruster to one core, which is what the neutrino connector does.
     *
     * <p>The two have to be on the same physics body: a thruster on another ship cannot help fly
     * this one, and silently wiring it up would just look like a broken core.
     */
    public static boolean link(net.minecraft.world.level.Level level, BlockPos corePos, BlockPos thrusterPos,
                               Player player) {
        if (!(level.getBlockEntity(corePos) instanceof HullCoreBlockEntity core)
                || !(level.getBlockEntity(thrusterPos) instanceof SmallThrusterBlockEntity)) {
            return false;
        }
        if (core.thrusters.contains(thrusterPos)) {
            return false;
        }
        if (core.thrusters.size() >= MAX_THRUSTERS) {
            say(player, "deepspacedeployer.flight.core_full", MAX_THRUSTERS);
            return false;
        }
        if (SableCompat.worldCenter(level, corePos).distanceTo(SableCompat.worldCenter(level, thrusterPos))
                > MAX_LENGTH) {
            say(player, "deepspacedeployer.flight.too_far", (int) MAX_LENGTH);
            return false;
        }
        if (!SableCompat.isSameBody(level, corePos, thrusterPos)) {
            say(player, "deepspacedeployer.flight.other_body");
            return false;
        }
        core.thrusters.add(thrusterPos);
        if (level.getBlockEntity(thrusterPos) instanceof SmallThrusterBlockEntity thruster) {
            thruster.setCommander(corePos);
        }
        core.setChanged();
        core.refreshWires(true);
        return true;
    }

    /** Cuts one thruster loose, and lets go of it at the same time. */
    public boolean unlink(BlockPos thrusterPos) {
        if (!thrusters.remove(thrusterPos)) {
            return false;
        }
        if (level != null && level.getBlockEntity(thrusterPos) instanceof SmallThrusterBlockEntity be) {
            be.release();
            be.setCommander(null);
        }
        setChanged();
        refreshWires(true);
        return true;
    }

    /** Cuts every wire at once. */
    public void unlinkAll() {
        if (thrusters.isEmpty()) {
            return;
        }
        for (BlockPos pos : thrusters) {
            if (level != null && level.getBlockEntity(pos) instanceof SmallThrusterBlockEntity be) {
                be.release();
                be.setCommander(null);
            }
        }
        thrusters.clear();
        setChanged();
        refreshWires(true);
    }

    public boolean hasThruster(BlockPos pos) {
        return thrusters.contains(pos);
    }

    /**
     * The whole structure has been moved by this much, so every wire moves with it.
     *
     * <p>The thrusters were wired up by position, and the positions of a hull that has just been
     * assembled are not the positions it was built in. Without this the wiring would be pointing at
     * empty air the moment a ship left the hangar, and a flight computer with nothing to fly looks
     * exactly like a flight computer that does not work.
     */
    public void shiftedBy(BlockPos shift) {
        if (shift.equals(BlockPos.ZERO)) {
            return;
        }
        for (int i = 0; i < thrusters.size(); i++) {
            thrusters.set(i, thrusters.get(i).offset(shift));
        }
        setChanged();
        refreshWires(true);
    }

    /**
     * Names what this bank of thrusters cannot do, at the moment of arming.
     *
     * <p>Geometry, not tuning: no amount of gain turns a hull about an axis its thrusters cannot make
     * a torque about, and no trim holds up a ship whose nozzles all face sideways. A captain told
     * which one is wrong has one thing to go and change; a captain who is not told spends the evening
     * turning knobs in the settings screen.
     */
    private void warnAboutBank(Player player) {
        if (player == null) {
            return;
        }
        int missing = control.cannotDo();
        if ((missing & FlightControl.CANNOT_LIFT) != 0) {
            player.displayClientMessage(
                    Component.translatable("deepspacedeployer.flight.warn_cannot_lift").withStyle(ChatFormatting.RED), false);
        }
        if ((missing & FlightControl.CANNOT_TURN) != 0) {
            player.displayClientMessage(
                    Component.translatable("deepspacedeployer.flight.cannot_attitude").withStyle(ChatFormatting.RED), false);
        }
        if ((missing & FlightControl.CANNOT_HOLD) != 0) {
            player.displayClientMessage(
                    Component.translatable("deepspacedeployer.flight.cannot_hold").withStyle(ChatFormatting.RED), false);
        }
    }

    /** Arms the core, or stands it down. Arming takes the place it is hanging at as the one to keep. */
    public void toggle(Player player) {
        enabled = !enabled;
        if (enabled) {
            haveTarget = false;
            control.reset();
            if (thrusters.isEmpty()) {
                say(player, "deepspacedeployer.flight.armed_no_thrusters");
            } else {
                say(player, "deepspacedeployer.flight.armed", thrusters.size());
                warnAboutBank(player);
            }
            if (player != null) {
                player.displayClientMessage(Component.translatable("deepspacedeployer.flight.pilot_keys")
                        .withStyle(ChatFormatting.AQUA), false);
            }
        } else {
            releaseAll();
            releasePilot(true);
            say(player, "deepspacedeployer.flight.disarmed");
        }
        setChanged();
        // one line per right-click, because "it will not steady itself" has half a dozen causes and
        // this is the only one of them that leaves a trace behind afterwards
        ImpactDrillModule.LOGGER2.info("[flight] core at {} {} with {} thruster(s), on a physics body: {}",
                worldPosition, enabled ? "armed" : "stood down", thrusters.size(), inPhysics);
    }

    /** The player at the controls of this core, or null. */
    public UUID pilot() {
        return pilot;
    }

    /** What the pilot is called, for the readout. */
    public String pilotName() {
        return pilotName;
    }

    /** Takes a player's hands onto the stick, and tells their client it has them. */
    private void takePilot(Player player) {
        pilot = player.getUUID();
        pilotName = player.getName().getString();
        handsQuiet = 0;
        control.pilot().silence();
        if (player instanceof ServerPlayer server) {
            PacketDistributor.sendToPlayer(server, new PilotPayloads.Taken(worldPosition, true));
        }
    }

    /** Lets go of whoever is at the controls. */
    private void releasePilot(boolean tell) {
        if (pilot == null) {
            return;
        }
        if (tell && level != null && level.getServer() != null) {
            ServerPlayer server = level.getServer().getPlayerList().getPlayer(pilot);
            if (server != null) {
                PacketDistributor.sendToPlayer(server, new PilotPayloads.Taken(worldPosition, false));
            }
        }
        pilot = null;
        pilotName = null;
        handsQuiet = PILOT_SILENCE;
        control.pilot().silence();
    }

    /**
     * The pilot's hands, arriving from the client.
     *
     * <p>Checked rather than trusted: the core has to be armed, the player has to be at the console
     * rather than across the world, and the stick has to be theirs - the first player to move it has
     * it, and it comes back to nobody when they are done. A hull that can be flown by whoever is
     * nearest is a hull that gets flown by the wrong person.
     */
    public void takeOrder(ServerPlayer player, PilotPayloads.Order order) {
        if (!enabled) {
            return;
        }
        /*
         * How far the console is from the captain is measured out in the world and not in the ship's own
         * coordinates, because that is where the captain is. A console inside a physics structure keeps
         * the same local coordinates however far the ship has flown, so measuring the reach there would
         * have it drift away from the pilot as soon as the ship moved - and the orders would be dropped
         * one after another for being shouted from too far away, with the ship sitting right under them.
         */
        net.minecraft.world.phys.Vec3 console = SableCompat.worldCenter(player.level(), worldPosition);
        double reach = player.distanceToSqr(console.x, console.y, console.z);
        if (reach > PILOT_REACH * PILOT_REACH) {
            return;
        }
        if (pilot != null && !pilot.equals(player.getUUID())) {
            return;
        }
        if (pilot == null) {
            pilot = player.getUUID();
            pilotName = player.getName().getString();
        }
        FlightControl.Pilot hands = control.pilot();
        hands.forward = order.forward();
        hands.sideways = order.sideways();
        hands.upward = order.upward();
        hands.pitch = order.pitch();
        hands.yaw = order.yaw();
        hands.roll = order.roll();
        hands.autoLevel = order.autoLevel();
        handsQuiet = 0;
    }

    private void releaseAll() {
        if (level == null) {
            return;
        }
        for (BlockPos pos : thrusters) {
            if (level.getBlockEntity(pos) instanceof SmallThrusterBlockEntity be) {
                be.release();
            }
        }
    }

    private static void say(Player player, String key, Object... args) {
        if (player != null) {
            player.displayClientMessage(Component.translatable(key, args), true);
        }
    }

    // ------------------------------------------------------------------ ticking

    /** Once a tick, on the server: tidy the wiring up and keep the drawn wires where they belong. */
    public void tick() {
        if (level == null || level.isClientSide) {
            return;
        }
        ticker++;
        if (!enabled) {
            releaseAll();
            releasePilot(true);
        } else if (pilot != null && ++handsQuiet > PILOT_SILENCE) {
            // twenty ticks of quiet: a client that stopped talking is not flying this any more
            control.pilot().silence();
        }
        if (ticker % LINK_CHECK_INTERVAL == 0 && dropDeadLinks()) {
            setChanged();
        }
        if (ticker % WIRE_REFRESH_INTERVAL == 0) {
            refreshWires(false);
        }
        reportSelfTest();
    }

    /**
     * Says whatever the self test has concluded, to whoever is close enough to be watching it.
     *
     * <p>The verdicts are reached on the physics thread, which cannot talk to players; they are left
     * in a queue for this, the server thread, to read out. If nobody is within shouting distance the
     * lines are dropped rather than kept: a self test is something somebody is standing next to
     * waiting for, and three chat lines arriving an hour later because a captain walked off would be
     * worse than not saying them at all.
     */
    private void reportSelfTest() {
        if (selftestLines.isEmpty()) {
            return;
        }
        Player near = level.getNearestPlayer(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5,
                worldPosition.getZ() + 0.5, 32.0, false);
        for (Component line = selftestLines.poll(); line != null; line = selftestLines.poll()) {
            if (near != null) {
                near.displayClientMessage(line, false);
            }
        }
    }

    /** Drops wires to thrusters that are no longer there, without confusing an unloaded chunk for one. */
    private boolean dropDeadLinks() {
        boolean dropped = thrusters.removeIf(pos -> level.isLoaded(pos)
                && !(level.getBlockEntity(pos) instanceof SmallThrusterBlockEntity));
        if (dropped) {
            // this is what a ship being assembled used to do to its own wiring: every block moves to
            // a new address, and the wires were left pointing at the old ones
            ImpactDrillModule.LOGGER2.info("[flight] core at {} lost a wire: nothing at that address any more,"
                    + " {} thruster(s) left", worldPosition, thrusters.size());
        }
        return dropped;
    }

    /** Recomputes where each wired thruster is, in this block's own frame, and tells the client. */
    private void refreshWires(boolean force) {
        float[] next;
        if (thrusters.isEmpty()) {
            next = new float[0];
        } else {
            // four to a wire: the far end in this block's own frame, and whether it is still attached
            next = new float[thrusters.size() * 4];
            for (int i = 0; i < thrusters.size(); i++) {
                BlockPos pos = thrusters.get(i);
                Vec3 offset = SableCompat.toLocalOffset(level, worldPosition,
                        SableCompat.worldCenter(level, pos));
                next[i * 4] = (float) offset.x;
                next[i * 4 + 1] = (float) offset.y;
                next[i * 4 + 2] = (float) offset.z;
                // A ship that has come apart still knows where the other half is, so the wire is
                // drawn - but drawn broken, because that is what it is. Cutting it instead would
                // leave the captain with no way to tell a wire that snapped from one never made.
                next[i * 4 + 3] = SableCompat.isSameBody(level, worldPosition, pos) ? 1.0f : 0.0f;
            }
        }
        if (force || changed(next, wires)) {
            wires = next;
            syncToClient();
        }
    }

    private static boolean changed(float[] a, float[] b) {
        if (a.length != b.length) {
            return true;
        }
        for (int i = 0; i < a.length; i++) {
            if (Math.abs(a[i] - b[i]) > 0.002f) {
                return true;
            }
        }
        return false;
    }

    private void syncToClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
    }

    // ------------------------------------------------------------------ the physics side

    /**
     * Once a tick, before the physics runs: work out what gravity is here.
     *
     * <p>The body's vertical speed changed by however much the thrusters pushed it minus however
     * much gravity pulled - so with the order it was given taken off the measurement, what is left
     * is gravity. Only worth doing while the thrusters are actually managing what they were asked
     * for; a hull that is out of puff tells you about its engines, not about the planet.
     */
    @Override
    public void sable$tick(ServerSubLevel subLevel) {
        if (!enabled) {
            lastGravityValid = false;
            return;
        }
        RigidBodyHandle handle = RigidBodyHandle.of(subLevel);
        if (handle == null || !handle.isValid()) {
            lastGravityValid = false;
            return;
        }
        handle.getLinearVelocity(readLinear);
        long now = subLevel.getLevel().getGameTime();
        if (now % 200L == 0L) {
            readGravity(subLevel);
        }
        if (lastGravityValid && control.unmet() < GRAVITY_TRUST) {
            double seconds = (now - lastGravityTick) * 0.05;
            if (seconds > 0.001 && seconds < 0.5) {
                double measured = (readLinear.y - velocityLast.y) / seconds;
                control.measureGravity(measured, control.demandedVerticalAccel());
            }
        }
        velocityLast.set(readLinear);
        lastGravityTick = now;
        lastGravityValid = true;
        if (now % STATE_LOG_INTERVAL == 0L) {
            logState();
        }
    }

    /**
     * A line about the hull every few seconds while the core is flying it.
     *
     * <p>A ship that will not sit still looks the same from the outside whatever part of the law is
     * at fault, and the numbers are what tell them apart. A large tilt with little spin is levelling
     * torque that is too weak; a large spin with a small tilt is damping that is too weak; a hull
     * that is not even level in the first place, with altitude wandering, is one whose thrusters
     * cannot do what they are asked - and that shows up as {@code unmet}, not as anything about the
     * hull at all.
     *
     * <p>Only while armed, and only every five seconds, so it costs nothing and does not bury the
     * rest of the log.
     */
    private void logState() {
        FlightControl.State state = control.state();
        double tilt = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, state.up.y))));
        ImpactDrillModule.LOGGER2.info("[flight] at {} flying: tilt={}deg rate={}deg/s climb={} blocks/s"
                        + " off={} blocks hold={} now={} mass={} thrust={}N want={} effort={} unmet={}"
                        + " (push {} turn {}) thrusters={} broken={} lift={} station={}",
                worldPosition, round(tilt), round(Math.toDegrees(state.rate.length())),
                round(state.velocity.y), round(state.target.distance(state.position)),
                round(state.target.y), round(state.position.y),
                Math.round(state.mass), Math.round(availableThrust()),
                round(control.demandedVerticalAccel()),
                // one decimal: a hull light enough to hang on a tenth of a percent of its thrust is
                // doing nothing wrong, and a whole number would read as "not firing at all"
                String.format(java.util.Locale.ROOT, "%.1f", control.saturation() * 100.0),
                round(control.unmet()), round(control.unmetForce()), round(control.unmetTorque()),
                thrusters.size(), detached(), canLift(), canHoldStation());
        if (!(control.unmet() < 0.4)) {
            logStuck();
        }
    }

    /** True when every number in the vector is a number at all. */
    private static boolean isFinite(Vector3dc vector) {
        return Double.isFinite(vector.x()) && Double.isFinite(vector.y()) && Double.isFinite(vector.z());
    }

    /** True when the whole tensor is numbers, which a body coming apart cannot promise. */
    private static boolean isFinite(org.joml.Matrix3dc matrix) {
        for (int column = 0; column < 3; column++) {
            for (int row = 0; row < 3; row++) {
                if (!Double.isFinite(matrix.get(row, column))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static String round(double value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }

    /**
     * The working, when the bank cannot do what it was asked.
     *
     * <p>One line, only while something is badly unmet, saying what was wanted, what the nozzles are
     * and what they were told. "The hull will not hold still" has too many causes to argue about
     * from the outside - no nozzle facing the right way, one facing the wrong way cancelling
     * another, an arm that is nought, a torque demand nothing can answer - and this tells them apart
     * in one look instead of one build.
     */
    private void logStuck() {
        FlightControl.State state = control.state();
        Vector3d need = control.demandedForce();
        Vector3d turn = control.demandedTorque();
        StringBuilder nozzles = new StringBuilder();
        for (int i = 0; i < control.nozzles().size(); i++) {
            FlightControl.Nozzle nozzle = control.nozzles().get(i);
            nozzles.append(String.format(java.util.Locale.ROOT,
                    "%n    [%d] %s push=(%.2f %.2f %.2f) arm=(%.2f %.2f %.2f) throttle=%.4f",
                    i, nozzle.attached ? "wired" : "lost", nozzle.direction.x, nozzle.direction.y,
                    nozzle.direction.z, nozzle.arm.x, nozzle.arm.y, nozzle.arm.z, control.throttle(i)));
        }
        ImpactDrillModule.LOGGER2.info("[flight] at {} stuck: need force=({} {} {}) torque=({} {} {})"
                        + " push{} turn{} span={} mass={} gravity={}{}",
                worldPosition, round(need.x), round(need.y), round(need.z),
                round(turn.x), round(turn.y), round(turn.z),
                round(control.unmetForce()), round(control.unmetTorque()),
                round(state.span), round(state.mass), round(state.gravity), nozzles);
    }

    /**
     * Every physics substep: read the body in its own frame, decide, and hand out the throttles.
     *
     * <p>All of it is in the body's frame, which is what Sable wants and also the only frame in
     * which a hull that has been rolled onto its side is still the same problem as one sitting flat.
     */
    @Override
    public void sable$physicsTick(ServerSubLevel subLevel, RigidBodyHandle handle, double timeStep) {
        inPhysics = true;
        if (!enabled || !handle.isValid()) {
            return;
        }
        MassData mass = subLevel.getMassTracker();
        if (mass == null || mass.isInvalid()) {
            return;
        }
        Vector3dc centre = mass.getCenterOfMass();
        if (centre == null) {
            return;
        }
        /*
         * A body in the middle of coming apart can report a mass, a centre or an inertia that is not
         * a number, and nothing built on those can be either. Worse, the force that comes out the far
         * end would be written into the body and stay there - a ship that stops answering its
         * controls for good. So the shape of the body is checked here, at the top, and a hull whose
         * numbers have gone is let go of rather than flown.
         */
        if (!isFinite(centre) || !isFinite(mass.getInertiaTensor())) {
            releaseAll();
            if (!warnedAboutBody) {
                warnedAboutBody = true;
                ImpactDrillModule.LOGGER2.warn("[flight] core at {}: the body it is on has numbers that are"
                        + " not numbers (mass {}, centre {}, inertia {}) - letting go rather than"
                        + " writing a broken force into it", worldPosition, mass.getMass(),
                        centre, mass.getInertiaTensor());
            }
            return;
        }

        var pose = subLevel.logicalPose();
        handle.getLinearVelocity(readLinear);
        handle.getAngularVelocity(readAngular);
        FlightControl.State state = control.state();
        if (!haveTarget) {
            // arming takes the point it is hanging at, and the way its nose happens to be pointing,
            // as the things to keep - so the answer to "hold still" is the spot the captain chose
            anchor.set(pose.position());
            pose.transformNormal(FORWARD, facing);
            haveTarget = true;
        }
        state.position.set(pose.position());
        /*
         * A hull that has been thrown, shoved or simply dropped does not have a place to hold yet: the
         * place follows it until it is slow enough to keep one, and then it is frozen and the hover
         * settles onto it. That is the whole of "it stops and hangs where it stopped" - and the log
         * line is there because where it decided to stop is the one thing about a thrown ship that
         * cannot be worked out afterwards from the deck.
         *
         * <p>Where it freezes is the place the hull is going to stop, not the place it happens to be:
         * a ship still doing half a block a second when the place froze under it would be flown onwards
         * past the point and then hauled back to it, and that is felt as a yank at the exact moment the
         * captain has let go and expects the ship to be settling. One braking distance ahead is where it
         * coasts to a standstill of its own accord.
         */
        boolean wasFollowing = anchorWasFollowing;
        boolean following = FlightControl.placeToHold(state.position, readLinear, anchor, anchor, timeStep);
        if (wasFollowing && !following) {
            FlightControl.stoppingPoint(state.position, readLinear, FlightControl.HOVER_BRAKE_ALPHA, anchor);
            ImpactDrillModule.LOGGER2.info("[flight] core at {}: hull settled, holding the point it will stop"
                            + " at ({}, {}, {})", worldPosition, Math.round(anchor.x), Math.round(anchor.y),
                    Math.round(anchor.z));
        }
        anchorWasFollowing = following;
        state.target.set(anchor);
        state.velocity.set(readLinear);
        pose.transformNormalInverse(readAngular, state.rate);
        pose.transformNormalInverse(WORLD_EAST, state.east);
        pose.transformNormalInverse(WORLD_UP, state.up);
        pose.transformNormalInverse(WORLD_SOUTH, state.south);
        pose.transformNormalInverse(facing, state.heading);
        state.mass = mass.getMass();
        state.inertia = mass.getInertiaTensor();
        // the pose is what turns every answer into the body's coordinates, so a hull whose pose has
        // gone is a hull nothing can be asked of
        if (!isFinite(state.east) || !isFinite(state.up) || !isFinite(state.south)
                || !Double.isFinite(state.mass) || !isFinite(state.velocity)) {
            releaseAll();
            if (!warnedAboutBody) {
                warnedAboutBody = true;
                ImpactDrillModule.LOGGER2.warn("[flight] core at {}: this hull is lying in a way that is not"
                        + " a way (position {}, east {}, up {}, south {}, mass {}) - letting go",
                        worldPosition, pose.position(), state.east, state.up, state.south, state.mass);
            }
            return;
        }

        double span = refreshNozzles(centre);
        state.span = span;
        // kept for the self test, which needs to know how far the hull has turned since it was kicked
        // and how much of that turning happened after the law had done its work
        lastOrientation.set(pose.orientation());

        /*
         * Nothing here watches the attitude any more.
         *
         * <p>The core used to keep an attitude target, take it when the hull was armed, and drag it
         * along behind a hull that was turning quickly, and the law pulled the ship towards it. That is
         * gone, and it is gone because it was asked for: a stabiliser must not turn the ship. Holding an
         * attitude is turning the ship - towards the attitude it was at when it was armed, which is a
         * decision the ship made for the pilot. What the law does about the attitude now is take the
         * spin out of it and nothing else, and the only thing that ever aims a hull is the hand on the
         * stick.
         */
        control.drive(timeStep);

        /*
         * The hull is pushed here, at its centre of mass, and nowhere else.
         *
         * <p>Every thruster used to push itself, at its own block, and the turning came out of the arms
         * the physics engine worked out for itself. That is the honest way to do it, and it was how this
         * was built - but it means the force reaching the body is the force of the geometry rather than
         * the force the solve planned, and those two are the same only while every arm, every attachment
         * and every lump of the hull sits exactly where the model says it does. This pack's other flight
         * controller writes the sum at the centre of mass, once, from the numbers its own solve used, and
         * its notes call that the single writer: no parasitic turning moments and no two writers racing.
         * That is what this does now; the thrusters below are told their throttles for the flame and the
         * readout rather than to push anything themselves.
         */
        Vector3d pushed = control.achievedForce(new Vector3d());
        Vector3d turned = control.achievedTorque(new Vector3d());
        if (isFinite(pushed) && isFinite(turned) && Double.isFinite(timeStep)) {
            handle.applyImpulseAtPoint(centre, pushed.mul(timeStep, new Vector3d()));
            handle.applyAngularImpulse(turned.mul(timeStep, new Vector3d()));
        }

        for (int i = 0; i < thrusters.size(); i++) {
            if (level.getBlockEntity(thrusters.get(i)) instanceof SmallThrusterBlockEntity thruster) {
                FlightControl.Nozzle nozzle = control.nozzles().get(i);
                // the throttle and the aim together: the law decided both, and the engine has to
                // point where the law thought it was pointing. Anything that is not a number stops
                // here rather than becoming a force on the ship.
                if (Double.isFinite(nozzle.yaw) && Double.isFinite(nozzle.pitch)) {
                    thruster.command(control.throttle(i), nozzle.yaw, nozzle.pitch);
                } else {
                    thruster.release();
                }
            }
        }

        frames++;
        lastTimeStep = Double.isFinite(timeStep) && timeStep > 0.0 ? timeStep : lastTimeStep;
        if (pendingSelfTest) {
            pendingSelfTest = false;
            startSelfTest(handle);
        }
        if (kickFrame >= 0) {
            judgeSelfTest();
        }
    }

    /** Asks the core to kick its own hull and judge the answer, from the server thread. */
    public void askForSelfTest() {
        pendingSelfTest = true;
    }

    /**
     * The kick: one radian per second of spin about the hull's own up, put in as an angular impulse.
     *
     * <p>An impulse rather than a torque because it is meant to be a shove and not a push: what is
     * being tested is whether the law can take a spin out of a hull, and the cleanest way to give it
     * one is to hand it the hull already turning. The inertia tensor is the real one, so the same kick
     * means the same spin on a barge and on a dinghy - which is the point of it being calibrated.
     */
    private void startSelfTest(RigidBodyHandle handle) {
        kickFrame = frames;
        untouchedOkFrames = 0;
        placeOkFrames = 0;
        saidDamping = false;
        saidUntouched = false;
        saidPlace = false;
        haveKickAttitude = false;
        kickedThrough = 0.0;
        kickedFrom.set(lastOrientation);
        Vector3d kick = new Vector3d(0.0, KICK_OMEGA, 0.0);
        if (control.state().inertia != null) {
            control.state().inertia.transform(kick);
        } else {
            kick.mul(Math.max(1.0, control.state().mass));
        }
        if (isFinite(kick)) {
            handle.applyAngularImpulse(kick);
        }
        say(Component.translatable("deepspacedeployer.selftest.kick", round(KICK_OMEGA))
                .withStyle(ChatFormatting.AQUA));
    }

    /**
     * The three verdicts, each one a threshold the hull has to stay inside for a while.
     *
     * <p>Once a verdict is passed it is not looked at again, so a hull that passes and is then shoved
     * by something else does not report a failure that its flight law had nothing to do with. The spin
     * is given a whole second to die before it is read, and the other two have to hold for two seconds
     * without a single step outside the threshold.
     *
     * <p>The middle one is the odd one out and the one worth having: it checks that nothing moved. The
     * hull is kicked, it turns, the spin dies, and where it ended up pointing is where it must stay -
     * because a stabiliser that pulls a ship back towards an attitude is a stabiliser that turns ships,
     * and it was asked for in as many words that this one must not. The angle it turned through is
     * checked as well, so that a verdict cannot be passed by a kick that never happened.
     */
    private void judgeSelfTest() {
        double since = (frames - kickFrame) * lastTimeStep;
        FlightControl.State state = control.state();
        int settleFrames = (int) Math.ceil(DAMPING_SECONDS / lastTimeStep);
        int holdFrames = (int) Math.ceil(HOLD_SECONDS / lastTimeStep);
        if (!saidDamping && frames > kickFrame + settleFrames) {
            double omega = state.rate.length();
            if (omega < DAMPING_PASS) {
                saidDamping = true;
                say(Component.translatable("deepspacedeployer.selftest.damping_pass",
                        round(omega)).withStyle(ChatFormatting.GREEN));
            }
        }
        /*
         * The not-touched verdict is measured from where the hull ended up once the spin had died, so
         * the kick itself is not counted against it: the hull was *meant* to turn. What is counted is
         * every degree it turns after that, which is the flight law putting its oar in.
         */
        if (!saidUntouched && frames > kickFrame + settleFrames) {
            if (stabiliserAimsTheHull()) {
                /*
                 * The stabiliser is set to bring the hull level, or to hold the pose it had when the
                 * stick was let go, and either of those is the law turning the ship on purpose. This
                 * verdict measures the opposite - that nothing turns it - so with one of those modes
                 * running it would fail by design, and a check that fails a captain's ship for doing
                 * what it was told is worse than no check at all. Which mode it is, is said instead,
                 * and the other two verdicts still mean what they always meant.
                 */
                saidUntouched = true;
                say(Component.translatable("deepspacedeployer.selftest.untouched_aimed",
                        stabiliserModeName()).withStyle(ChatFormatting.YELLOW));
            } else if (!haveKickAttitude) {
                heldAttitude.set(lastOrientation);
                haveKickAttitude = true;
            } else {
                FlightControl.attitudeError(lastOrientation, heldAttitude, scratchAttitude);
                double drifted = Math.toDegrees(scratchAttitude.length());
                double turned = Math.toDegrees(FlightControl.attitudeError(kickedFrom, lastOrientation,
                        scratchAttitude).length());
                kickedThrough = Math.max(kickedThrough, turned);
                if (drifted < ATTITUDE_PASS_DEGREES) {
                    untouchedOkFrames++;
                    if (untouchedOkFrames >= holdFrames && kickedThrough > 1.0) {
                        saidUntouched = true;
                        say(Component.translatable("deepspacedeployer.selftest.untouched_pass",
                                round(kickedThrough), round(drifted)).withStyle(ChatFormatting.GREEN));
                    }
                } else {
                    untouchedOkFrames = 0;
                }
            }
        }
        if (!saidPlace) {
            double off = state.target.distance(state.position);
            placeOkFrames = off < PLACE_PASS ? placeOkFrames + 1 : 0;
            if (placeOkFrames >= holdFrames) {
                saidPlace = true;
                say(Component.translatable("deepspacedeployer.selftest.place_pass", round(off),
                        round(since)).withStyle(ChatFormatting.GREEN));
            }
        }
        if (saidDamping && saidUntouched && saidPlace) {
            kickFrame = -1;
            say(Component.translatable("deepspacedeployer.selftest.done", round(since))
                    .withStyle(ChatFormatting.GREEN));
            return;
        }
        if (since < GIVE_UP_SECONDS) {
            return;
        }
        // out of time: say which of the three it was still waiting for, with the numbers in front of
        // it, and with the shortfall - because a hull whose thrusters cannot answer is a different
        // fault from a hull whose gains are wrong, and the two look identical in a chat message that
        // only says "does not hold"
        kickFrame = -1;
        say(Component.translatable("deepspacedeployer.selftest.failed", round(since))
                .withStyle(ChatFormatting.RED));
        if (!saidDamping) {
            say(Component.translatable("deepspacedeployer.selftest.damping_fail", round(state.rate.length()),
                    round(DAMPING_PASS)).withStyle(ChatFormatting.RED));
        }
        if (!saidUntouched) {
            FlightControl.attitudeError(lastOrientation, heldAttitude, scratchAttitude);
            say(Component.translatable("deepspacedeployer.selftest.untouched_fail",
                            round(Math.toDegrees(scratchAttitude.length())),
                            round(ATTITUDE_PASS_DEGREES),
                            round(control.unmetTorque() * 100.0))
                    .withStyle(ChatFormatting.RED));
        }
        if (!saidPlace) {
            say(Component.translatable("deepspacedeployer.selftest.place_fail", round(state.target.distance(state.position)),
                            round(PLACE_PASS), round(control.unmetForce() * 100.0))
                    .withStyle(ChatFormatting.RED));
        }
        saidDamping = true;
        saidUntouched = true;
        saidPlace = true;
    }

    /**
     * Whether the attitude stabiliser is set to aim the hull.
     *
     * <p>The self test's second verdict is that nothing turns the ship. Two of the stabiliser's modes
     * turn it as their whole purpose, so on a hull flying with one of those the verdict cannot be
     * asked - see {@link #judgeSelfTest}.
     */
    private boolean stabiliserAimsTheHull() {
        int mode = (int) Math.rint(control.tune(FlightControl.TUNE_ATTITUDE_MODE));
        return mode == FlightControl.ATTITUDE_LEVEL || mode == FlightControl.ATTITUDE_HOLD;
    }

    /** The stabiliser's mode as a captain would name it, for the self test's message. */
    private Component stabiliserModeName() {
        return switch ((int) Math.rint(control.tune(FlightControl.TUNE_ATTITUDE_MODE))) {
            case FlightControl.ATTITUDE_OFF -> Component.translatable("deepspacedeployer.tune.attitude_off");
            case FlightControl.ATTITUDE_HOLD -> Component.translatable("deepspacedeployer.tune.attitude_hold");
            case FlightControl.ATTITUDE_LEVEL -> Component.translatable("deepspacedeployer.tune.attitude_level");
            default -> Component.translatable("deepspacedeployer.tune.attitude_damp");
        };
    }

    /** Queues a line for the server thread to say, since this one is not allowed to talk to players. */
    private void say(Component line) {
        selftestLines.add(line);
        ImpactDrillModule.LOGGER2.info("[flight] selftest at {}: {}", worldPosition, line.getString());
    }

    /**
     * Lines the thrusters up against the physics body's centre of mass.
     *
     * <p>The arm from the centre of mass is what turns a nozzle's push into roll and pitch, so it
     * has to be recomputed as the ship is built on; the throttles already in the list are left alone,
     * because the solve starts from them and that is what keeps the answer steady.
     *
     * @return the hull's size around the centre of mass, used to weigh torque against force
     */
    private double refreshNozzles(Vector3dc centre) {
        List<FlightControl.Nozzle> nozzles = control.nozzles();
        while (nozzles.size() < thrusters.size()) {
            nozzles.add(new FlightControl.Nozzle());
        }
        while (nozzles.size() > thrusters.size()) {
            nozzles.remove(nozzles.size() - 1);
        }
        double span = 2.0;
        for (int i = 0; i < thrusters.size(); i++) {
            BlockPos pos = thrusters.get(i);
            FlightControl.Nozzle entry = nozzles.get(i);
            if (!(level.getBlockEntity(pos) instanceof SmallThrusterBlockEntity thruster)) {
                // a wire whose thruster has gone quiet pushes nothing until the link is tidied away
                entry.direction.set(0.0, 0.0, 0.0);
                entry.arm.set(0.0, 0.0, 0.0);
                entry.attached = false;
                continue;
            }
            // A ship that has come apart keeps its wiring drawn, but a thruster on the other half is
            // not a thruster this hull can use: pushing it would shove the wreckage it is bolted to
            // and leave this half to fall. So a wire that no longer spans one body is let go slack.
            boolean attached = SableCompat.isSameBody(level, worldPosition, pos);
            if (entry.attached != attached) {
                ImpactDrillModule.LOGGER2.info("[flight] core at {}: the thruster at {} {}", worldPosition, pos,
                        attached ? "is on this hull again" : "has broken away onto another body");
            }
            entry.attached = attached;
            Direction nozzle = thruster.getBlockState().getValue(SmallThrusterBlock.FACING);
            // the flame leaves by the nozzle, so the hull is pushed the other way
            entry.mount.set(-nozzle.getStepX(), -nozzle.getStepY(), -nozzle.getStepZ());
            entry.direction.set(entry.mount);
            entry.pitchHinge.set(SmallThrusterBlockEntity.hingeFor(nozzle));
            entry.gimbal = thruster.gimbalLimit();
            entry.arm.set(pos.getX() + 0.5 - centre.x(), pos.getY() + 0.5 - centre.y(),
                    pos.getZ() + 0.5 - centre.z());
            entry.maxThrust = SmallThrusterBlockEntity.MAX_THRUST;
            span = Math.max(span, 2.0 * entry.arm.length());
        }
        return span;
    }

    /** How many wired thrusters are no longer on this hull, for the readout. */
    public int detached() {
        int count = 0;
        for (FlightControl.Nozzle nozzle : control.nozzles()) {
            if (!nozzle.attached) {
                count++;
            }
        }
        return count;
    }

    /** What the wired thrusters can push with together, in newtons. */
    public double availableThrust() {
        double total = 0.0;
        for (FlightControl.Nozzle nozzle : control.nozzles()) {
            if (nozzle.attached) {
                total += nozzle.maxThrust;
            }
        }
        return total;
    }

    /** True when the hull can be held up: something points along the world's up. */
    public boolean canLift() {
        return control.canLift();
    }

    /** True when the hull can be held in place: something points each way round its flat plane. */
    public boolean canHoldStation() {
        return control.canHoldStation();
    }

    // ------------------------------------------------------------------ readout

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.translatable("block.impact_drill.hull_core").withStyle(ChatFormatting.WHITE));
        tooltip.add(Component.translatable(enabled ? "deepspacedeployer.flight.running" : "deepspacedeployer.flight.stopped",
                        thrusters.size())
                .withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        if (pilot != null) {
            tooltip.add(Component.translatable("deepspacedeployer.flight.pilot",
                            pilotName == null ? "?" : pilotName)
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        FlightControl.State state = control.state();
        if (thrusters.isEmpty()) {
            tooltip.add(Component.translatable("deepspacedeployer.flight.no_wires").withStyle(ChatFormatting.RED));
            return true;
        }
        if (!inPhysics) {
            // the commonest reason for a ship that will not steady itself is a console that is not
            // on a ship at all: nothing has ever asked it to compute
            tooltip.add(Component.translatable("deepspacedeployer.flight.not_on_a_body").withStyle(ChatFormatting.RED));
            return true;
        }
        tooltip.add(Component.translatable("deepspacedeployer.flight.effort",
                        String.format("%.1f", control.saturation() * 100.0))
                .withStyle(ChatFormatting.AQUA));
        // and the one number that decides whether any of this can work at all: a hull heavier than
        // its thrusters can hold is not a control problem and never will be
        double weight = state.mass * state.gravity;
        double thrust = availableThrust();
        tooltip.add(Component.translatable("deepspacedeployer.flight.lift", Math.round(thrust), Math.round(weight))
                .withStyle(thrust > weight ? ChatFormatting.GREEN : ChatFormatting.RED));
        tooltip.add(Component.translatable("deepspacedeployer.flight.altitude",
                        String.format("%.1f", state.position.y), String.format("%.1f", state.target.y))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("deepspacedeployer.flight.offset",
                        String.format("%.2f", state.target.distance(state.position)))
                .withStyle(ChatFormatting.GRAY));
        // the two halves of the demand, kept apart because "it will not hold its place" and "it will
        // not hold its attitude" are different faults with different answers, and a hull can be doing
        // one of them perfectly while failing at the other
        tooltip.add(Component.translatable("deepspacedeployer.flight.push_shortfall",
                        String.format("%.0f", control.unmetForce() * 100.0))
                .withStyle(control.unmetForce() < 0.15 ? ChatFormatting.GREEN : ChatFormatting.RED));
        tooltip.add(Component.translatable("deepspacedeployer.flight.turn_shortfall",
                        String.format("%.0f", control.unmetTorque() * 100.0))
                .withStyle(control.unmetTorque() < 0.15 ? ChatFormatting.GREEN : ChatFormatting.RED));
        tooltip.add(Component.translatable("deepspacedeployer.flight.climb",
                        String.format("%+.2f", state.velocity.y), String.format("%.2f", state.gravity))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("deepspacedeployer.flight.tilt",
                        String.format("%.1f", Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, state.up.y))))),
                        String.format("%.1f", Math.toDegrees(state.rate.length())))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("deepspacedeployer.flight.mass", String.format("%.0f", state.mass))
                .withStyle(ChatFormatting.DARK_GRAY));
        int broken = detached();
        if (broken > 0) {
            tooltip.add(Component.translatable("deepspacedeployer.flight.broken", broken)
                    .withStyle(ChatFormatting.RED));
        }
        // and the two things no amount of arithmetic can supply: a push upwards, and a push sideways
        if (!canLift()) {
            tooltip.add(Component.translatable("deepspacedeployer.flight.cannot_lift").withStyle(ChatFormatting.RED));
        }
        if (!control.canLevel()) {
            tooltip.add(Component.translatable("deepspacedeployer.flight.cannot_level").withStyle(ChatFormatting.RED));
        }
        if (!canHoldStation()) {
            tooltip.add(Component.translatable("deepspacedeployer.flight.cannot_station")
                    .withStyle(ChatFormatting.RED));
        }
        return true;
    }

    // ------------------------------------------------------------------ saving

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("Enabled", enabled);
        tag.putDouble("AnchorX", anchor.x);
        tag.putDouble("AnchorY", anchor.y);
        tag.putDouble("AnchorZ", anchor.z);
        tag.putDouble("FacingX", facing.x);
        tag.putDouble("FacingY", facing.y);
        tag.putDouble("FacingZ", facing.z);
        tag.putBoolean("HaveTarget", haveTarget);
        tag.putDouble("Gravity", control.state().gravity);
        tag.putLongArray("Thrusters", thrusters.stream().mapToLong(BlockPos::asLong).toArray());
        // the knobs the multi-tool turns: a captain who has dialled a ship in has dialled that ship in,
        // and a setting that forgets itself when the core is picked up is a setting nobody will bother
        // to find twice. The names live in the law, beside the indices they have to match.
        for (int i = 0; i < FlightControl.TUNE_COUNT; i++) {
            tag.putDouble(FlightControl.TUNE_KEYS[i], control.tune(i));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        enabled = tag.getBoolean("Enabled");
        // A core saved by an older build knows only a height, not the point it was hanging at. It is
        // left with no point at all rather than the one the missing numbers would read as, which is
        // the origin: a hull told to hang at the corner of the world spends its time trying to fly
        // there, and looks exactly like a flight law that does not work. It takes a fresh point on
        // the next step, which is where it is standing, which is what the captain meant anyway.
        haveTarget = tag.contains("AnchorX") && tag.getBoolean("HaveTarget");
        if (tag.contains("AnchorX")) {
            anchor.set(tag.getDouble("AnchorX"), tag.getDouble("AnchorY"), tag.getDouble("AnchorZ"));
        }
        if (tag.contains("FacingX")) {
            facing.set(tag.getDouble("FacingX"), tag.getDouble("FacingY"), tag.getDouble("FacingZ"));
        }
        if (tag.contains("Gravity")) {
            control.state().gravity = tag.getDouble("Gravity");
        }
        thrusters.clear();
        for (long packed : tag.getLongArray("Thrusters")) {
            thrusters.add(BlockPos.of(packed));
        }
        if (tag.contains("Wire")) {
            // a sync packet: the wires are what the renderer draws, and they only come this way
            wires = unpackWires(tag.getIntArray("Wire"));
            syncedEffort = tag.getFloat("Effort");
        }
        for (int i = 0; i < FlightControl.TUNE_COUNT; i++) {
            if (tag.contains(FlightControl.TUNE_KEYS[i])) {
                control.setTune(i, tag.getDouble(FlightControl.TUNE_KEYS[i]));
            }
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putIntArray("Wire", packWires());
        tag.putFloat("Effort", (float) control.saturation());
        // the tuning screen draws what the core is actually set to, which means the client has to be
        // told: the numbers live on the server, and a screen showing its own guess would drift from
        // the ship the moment the two disagreed about a clamp
        for (int i = 0; i < FlightControl.TUNE_COUNT; i++) {
            tag.putDouble(FlightControl.TUNE_KEYS[i], control.tune(i));
        }
        return tag;
    }

    /**
     * Sets one of the four knobs, from the tuning screen.
     *
     * <p>Clamped here rather than trusted from the client, and answered with what it ended up as: the
     * screen shows what the core says, so a number the core refused is a number the captain sees it
     * refuse rather than a number that quietly did nothing.
     */
    public double tune(int index, double value) {
        double now = control.setTune(index, value);
        setChanged();
        syncToClient();
        return now;
    }

    /** One of the four knobs as it stands, for the tuning screen - on either side. */
    public double tune(int index) {
        return control.tune(index);
    }

    /** Puts all four back to as-built. */
    public void resetTuning() {
        control.resetTuning();
        setChanged();
        syncToClient();
    }

    /**
     * The wire offsets as thousandths of a block.
     *
     * <p>NBT has no float array, and a hundredth of a block is finer than a beam two pixels across
     * needs to know where its far end is.
     */
    private int[] packWires() {
        int[] packed = new int[wires.length];
        for (int i = 0; i < wires.length; i++) {
            packed[i] = Math.round(wires[i] * 1000.0f);
        }
        return packed;
    }

    private static float[] unpackWires(int[] packed) {
        float[] unpacked = new float[packed.length];
        for (int i = 0; i < packed.length; i++) {
            unpacked[i] = packed[i] / 1000.0f;
        }
        return unpacked;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void setRemoved() {
        if (level != null && !level.isClientSide) {
            releaseAll();
        }
        super.setRemoved();
    }
}
