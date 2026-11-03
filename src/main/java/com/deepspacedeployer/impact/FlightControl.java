package com.deepspacedeployer.impact;

import org.joml.Matrix3dc;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

/**
 * The flight law: what a hull core works out from the physics body it is bolted to, and how that
 * turns into a throttle for each thruster wired to it.
 *
 * <p>The law is written in the world, because "hang exactly here and point exactly that way" is a
 * statement about the world and not about the hull. A hull rolled onto its side is the same problem
 * as one sitting flat, and the arithmetic should not care which it is. The one place the hull's own
 * frame comes into it is at the end, where a force has to be handed to Sable in the body's
 * coordinates; the three basis directions in {@link State} are what that costs.
 *
 * <p>Two halves. The first reads the body and asks for a force and a torque: hold the point it was
 * told to hang at, hold the way its nose was pointing, cancel gravity, brake every drift, and let a
 * slow integral take out whatever is left over. The second shares that demand out among however many
 * thrusters are wired up, which is a small constrained least squares - every thruster can only push,
 * never pull, so it is solved by taking steps downhill and stopping at the walls.
 */
public final class FlightControl {

    // ------------------------------------------------------------------ tuning

    /** Gravity to cancel before anything else is asked for, in blocks per second squared. */
    public static final double GRAVITY_FALLBACK = 11.0;

    /*
     * The law below is the pack's other flight controller's, gain for gain, because its ships are the
     * ones that feel steady and this one's did not. Three things about it are what make it steady, and
     * none of them is a gain:
     *
     *   1. The stick commands a *rate*, and the rotation channel is a servo on that rate (RATE_KP)
     *      rather than a shove with a brake on it - so letting go of the stick is asking for nought and
     *      the ship stops turning, instead of drifting down from whatever the shove had built up.
     *   2. Every rate demand goes through FlightEnvelope.limitRate, which refuses any acceleration that
     *      could carry the rate past what was asked for inside a quarter of a second. Nothing overshoots,
     *      so nothing has to be recovered from, so nothing wobbles.
     *   3. The translation channel is a velocity loop (LIN_KP) with an integral (LIN_KI) that takes out
     *      a steady push - and the height is held by a plain PD (ALTITUDE_KP/KD) on top of an exact
     *      gravity feed-forward (HOVER_SCALE). No spring towards a point anywhere, which is where this
     *      law's own turning circles came from.
     */
    /**
     * The rotation channel's gain, per second: how hard a rate is held. The pack's own `kw`, ten.
     */
    private static final double RATE_KP = 10.0;
    /** How fast a hull is to turn at full stick deflection, in radians per second. */
    private static final double STICK_RATE = 3.0;
    /*
     * The levelling loop's gains used to sit here as three constants. They are the attitude
     * stabiliser's own fields now - {@code attitudeKp} and {@code attitudeKd}, with the deadband
     * beside them - because they are what its screen turns, and a number a captain can dial is not a
     * constant.
     */
    /**
     * The velocity loop's gains, per second.
     *
     * <p>Five is the pack's own `velocityKp` - the coupling it applies to the velocity of a hull that is
     * being flown, as opposed to the half it uses for the gentler hover damper. It is ten times the
     * softer one and it is the number that makes a ship stop when it is shoved: half a block per second
     * squared per block per second lets a thrown hull coast twenty blocks before it is done, and five
     * brings it to rest in a couple. A captain who wants the looser feel has the damping knob, which
     * scales this and nowhere else.
     *
     * <p>The integral is the one thing added to the pack's own loop, and it is here because a hull that
     * creeps for ever under a steady wind was complained about in as many words: a damper alone settles
     * at a steady speed against a steady push, and an integral of the error takes that push out.
     */
    private static final double LIN_KP = 5.0;
    private static final double LIN_KI = 0.5;
    /**
     * The most trim the integral may hold, in blocks per second of accumulated error.
     *
     * <p>Six, which is three blocks per second squared of correction: enough to hold a hull against a
     * steady push of a third of gravity, and small enough that a ship pinned by something immovable
     * cannot build up a correction that flings it when it comes free. The pack's own limit is eighty,
     * which on a hull of this pack's masses is no limit at all.
     */
    private static final double LIN_I_MAX = 6.0;
    /** The height loop's gains, per the pack: two and three. */
    private static final double ALTITUDE_KP = 2.0;
    private static final double ALTITUDE_KD = 3.0;
    /** How much of gravity the feed-forward cancels. The pack ships 0.99; one is exact. */
    private static final double HOVER_SCALE = 1.0;
    /** How fast a hull is to be travelling at full deflection of the translation stick. */
    private static final double STICK_SPEED = 20.0;
    /** How fast the stick's up and down moves the height being held, in blocks per second. */
    private static final double STICK_CLIMB = 8.0;
    /** Below this much shortfall the thrusters are doing as they are told, so winding is safe. */
    private static final double WINDING_ALLOWED = 0.15;
    /**
     * Same, for spin. Eight radians per second squared, as the pack's other controller has it, and it
     * keeps the number for a reason worth keeping: it is a guard rather than a gain, so that a small
     * hull with a small inertia tensor cannot be flipped by its own attitude loop before the pilot has
     * finished sitting down. Every attitude demand is clamped to this before it is turned into torque.
     */
    public static final double MAX_ANGULAR_ACCEL = 8.0;
    /**
     * The same again for the pilot's own hand, ten times larger: the stick asks for fifteen radians per
     * second squared at full deflection and the two are added together, so the ceiling has to be well
     * above the stick's own number or a pilot could not ask for a turn while a spin was being taken out.
     */
    private static final double STICK_SPIN_CEILING = MAX_ANGULAR_ACCEL * 10.0;

    /**
     * Radians per second squared of levelling per unit of tilt, while the pilot holds the levelling key.
     *
     * <p>The only thing in this law that ever aims a hull, and it is a control rather than a
     * stabiliser: it does nothing unless a hand is on it.
     */
    private static final double ATTITUDE_GAIN = 5.0;
    /**
     * The angular damping, per second: how hard a spin is taken out of the hull.
     *
     * <p>Ten, which is the pack's other flight controller's own rate gain. That law holds an angular
     * velocity rather than damping one - the stick asks for a rate and the loop holds it at
     * {@code I·10·(wanted - actual)} - but for a ship that is not being asked to turn, the two come to
     * the same thing, and ten is the number its ships were tuned to. Six was this law's own guess and
     * read as slightly loose next to theirs. This is the whole of the attitude law: there is no
     * stiffness term beside it, because a stabiliser that pulls a ship towards an attitude is a
     * stabiliser that turns ships, and it was asked for in as many words that it must not.
     */
    private static final double ATTITUDE_KD = 10.0;
    /**
     * The fastest the hull is believed to be turning, in radians per second.
     *
     * <p>Every damping term in this law is a multiplication by the spin, so a number that is wrong by
     * a factor of a thousand is a torque that is wrong by a factor of a thousand - and a hull coming
     * apart, or one just unloaded and reloaded, can report exactly that. Twenty radians per second is
     * three turns a second: faster than anything is flown, slower than anything that would break
     * something. Clamped at the read, since that is where the number comes from.
     */
    private static final double RATE_CLAMP = 20.0;

    /**
     * How fast a hull has to be going before the point it is holding follows it, in blocks per
     * second.
     *
     * <p>This is the difference between a ship that is being thrown and one that is being flown: a
     * shove, a fall, a collision - anything above a brisk walk - and the place being held stops being
     * somewhere behind the hull and becomes wherever the hull is going to end up. The moment it is
     * slow enough again the place is frozen and the hull settles onto it. Without this a thrown ship
     * is dragged back to where it was thrown from, which is not what throwing it meant.
     */
    private static final double HOLD_FOLLOW_SPEED = 2.0;
    /*
     * The height loop, which is the pack's other flight controller's cascade, number for number.
     *
     * It is two loops and not one spring. The outer one turns how far off the height the hull is into
     * a climb rate it should be doing, and the inner one turns the difference between that rate and
     * the rate it has into an acceleration - with gravity added straight in, so the inner loop is
     * only ever working on the difference between the two rates and not on the weight of the ship.
     *
     * That structure is the whole reason this is being copied. A single spring and a brake settle
     * where the push of the world balances them; this one has a rate loop inside it that will not
     * rest until the hull is climbing at the rate the outer loop asked for, and the outer loop asks
     * for nothing at all once the hull is at its height. There is no integral anywhere in it, which
     * is the other thing worth copying: the trim that an integral would provide is already provided
     * by the inner loop's own gain, and an integral is a thing that winds up, overshoots and needs
     * forgetting - three failure modes this does not have.
     */
    /** How much climb rate is asked for per block of height error, per second. */
    private static final double HOVER_KP = 4.0;
    /** The most climb rate the outer loop may ask for, in blocks per second. */
    private static final double CLIMB_RATE = 4.0;
    /** Gain of the inner loop: acceleration per block per second of rate error. */
    private static final double CLIMB_KV = 4.0;
    /**
     * The most acceleration the height loop may ask for, in blocks per second squared.
     *
     * <p>It has to beat gravity with room to spare - this pack's is eleven - or a ship could never
     * lift off the ground, and it is a guard rather than a gain for the same reason the attitude
     * clamp is: a height error of a hundred blocks must not ask for a hundred blocks per second
     * squared.
     */
    private static final double HOVER_MAX_ALPHA = 20.0;
    /**
     * How hard the hull is expected to be able to brake, for the place it parks at.
     *
     * <p>When a hull is small enough to keep a place, the place is put where it is going to stop
     * rather than where it is (see {@link #stoppingPoint}), and this is the deceleration that guess
     * is made with. It is deliberately less than the thrusters can really do: a ship that parks a
     * little short of where it meant to is a nuisance, and one that is dragged backwards because the
     * guess was optimistic is the thing this exists to prevent.
     */
    public static final double HOVER_BRAKE_ALPHA = 3.0;
    /**
     * How hard the drift is braked and how hard a hull is held to its place, per second.
     *
     * <p>Six and a half, which is what critical damping works out at for the spring of ten below (twice
     * the square root) - and that pairing is the whole reason the ship parks instead of circling. The
     * pack's other controller keeps this at one per second for a ship being *flown*, with a much
     * softer position hold of its own; this law has one damper doing both jobs, so it is sized for the
     * job the spring needs and not for the feel of the other one. A captain who wants the older, looser
     * feel has the damping knob.
     */
    private static final double VELOCITY_DAMPING = 6.5;
    /**
     * How hard the sideways slip is damped while the stick is being held, per second.
     *
     * <p>This is the one that makes a ship track its nose. Yaw turns the hull and not the velocity it
     * has, so turning under power builds up a sideways slide that the pilot never asked for; damping
     * the sideways component - and only that one, the forward speed is left alone - is the whole of
     * what flight assist means here.
     */
    private static final double SLIP_KV = 2.0;
    /**
     * How hard a slow, steady drift is trimmed out, per second per second of wound-up velocity.
     *
     * <p>The integral of the horizontal velocity, which is how this law holds a place without a spring
     * towards one: a damper alone against a steady push settles at a steady speed and drifts for ever,
     * and the integral is what takes that push out. One per second, against a damper of six and a half,
     * makes the loop a heavily over-damped position hold - the pair reads as a spring of one with a
     * damper six times what critical damping would ask for - which is what keeps it from orbiting the
     * way a stiff spring does.
     */
    private static final double DRIFT_GAIN = 1.0;
    /**
     * The most trim the integral may wind up, in blocks per second of accumulated drift.
     *
     * <p>Three, which is three blocks per second squared of correction - enough to hold station against
     * a steady shove of a third of gravity on a loaded hull, and small enough that a ship pinned by
     * something immovable cannot build up a correction that flings it when it comes free.
     */
    private static final double WINDUP_LIMIT = 3.0;
    /**
     * The most acceleration the braking assists may ask for, in blocks per second squared.
     *
     * <p>This is the term that stops a ship which has been rammed, and it is the one a captain was
     * given a knob for, so it is allowed real authority - the same as the height loop's. What keeps it
     * from being violent is that it is proportional to speed and nothing else: it fades to nought
     * exactly as the hull comes to rest, so it cannot shove a parked ship about. The damping knob
     * scales it, which is what gives that knob somewhere to go.
     */
    private static final double BRAKE_ACCEL = 20.0;

    /*
     * The four knobs the multi-tool can turn, all of them multipliers on things above rather than
     * gains of their own.
     *
     * They are multipliers because that is what a captain can reason about: nought is "none of this",
     * one is "as built", two is "twice as much", and the numbers the law was ground-tested with stay
     * in one place instead of being overwritten by whatever was last typed in. Nought is allowed on
     * all but the gravity feed-forward, because a ship with no damping at all is a thing somebody will
     * want to try, and a ship that has forgotten gravity is not a ship.
     */
    /** How much of its momentum a hull is talked out of, per second, as a multiplier on the brakes. */
    private double momentum = 1.0;
    /** The same, on the attitude damping: how hard a spin is taken out. */
    private double spinDamping = 1.0;
    /** How hard the height loop answers being off its height, and the stick's climb-rate demand. */
    private double hoverGain = 1.0;
    /** What gravity is believed to be, as a multiplier on the feed-forward. One is as measured. */
    private double gravityGain = 1.0;
    /** How hard a slow, steady drift is trimmed out: the position hold, as a multiplier. */
    private double trimGain = 1.0;
    /** What each of those may be set to, and how far the last one is allowed from one. */
    private static final double MOST = 5.0;
    private static final double LEAST_GRAVITY = 0.2;
    private static final double MOST_GRAVITY = 2.0;

    /*
     * The attitude stabiliser - the pack's other controller builds this as a block of its own, and
     * this core keeps it as a mode with two gains behind it.
     *
     * <p>Off, damped only, brought level, or held at the attitude it had. The second is what this law
     * did before there was a stabiliser at all; the third is the default, because a hull that comes
     * to level on its own is what a captain means by steady; and the fourth is the pack's own
     * HOLD_CURRENT, taken while the stick is held so that letting go keeps the pose rather than
     * finding a new one. Both of the aimed modes leave yaw alone, as its LEVEL_NO_YAW leaves it: the
     * hull's up and the world's up say nothing about which way the nose points.
     */
    private int attitudeMode = ATTITUDE_LEVEL;
    private double attitudeKp = DEFAULT_ATTITUDE_KP;
    private double attitudeKd = DEFAULT_ATTITUDE_KD;
    /** The up held in {@link #ATTITUDE_HOLD}: refreshed while the stick is held, then frozen. */
    private final Vector3d heldUp = new Vector3d(0.0, 1.0, 0.0);
    private boolean haveHeldUp;
    /** The axis the stabiliser is correcting about this step, in the hull's own frame. */
    private final Vector3d levelling = new Vector3d();
    /** The world's up, in a hull's own frame while that hull is lying level. */
    private static final Vector3d UP_IN_BODY = new Vector3d(0.0, 1.0, 0.0);
    /** How far off the kept attitude a hull may be before the stabiliser bothers with it. */
    private static final double ATTITUDE_DEADBAND = 0.003;
    /** How far off level one may be before the stabiliser insists rather than suggests. */
    private static final double ATTITUDE_BANK = Math.toRadians(60.0);

    /*
     * The stick, in the terms the pack's other flight controller uses, because those are the numbers
     * a pilot's hands are already used to: a full deflection is sixty blocks per second squared of
     * thrust, and a full rotational deflection is fifteen radians per second squared of spin.
     *
     * What the stick is *not* is a second copy of the hover law. With the coupling on, the height is
     * the height loop's business and the stick only asks it for a climb rate; the drift is braked only
     * once the hands are off; and while the stick is held the only thing damped is the
     * sideways slip. That division of labour is the port - two writers on one channel is what makes a
     * coupled ship feel like it is being dragged in two directions at once, because it is.
     */
    /** Blocks per second squared asked for at full deflection of the translation stick. */
    private static final double STICK_ACCEL = 60.0;
    /** Radians per second squared asked for at full deflection of the rotation stick. */
    private static final double STICK_SPIN = 15.0;
    /** How much of its rated thrust a nozzle keeps with its throat at the far end of its swing. */
    private static final double EFFICIENCY_AT_THE_HINGE = 0.55;
    /**
     * How much of the turning the bank has failed to deliver is worth leaning a throat for.
     *
     * <p>Vectoring thrust exists to be used, and turning is where it earns its keep: a nozzle that
     * only ever points at the shove is a nozzle whose hinge is decoration. Each throat leans a little
     * further towards the direction its own arm turns the hull best, in proportion to how badly the
     * hull is turning short - so a hull whose attitude is being answered leans nought, and one that
     * cannot be turned at all leans everything it has. Swinging costs thrust (the square of the
     * cosine, about fifteen per cent at the hinge), which is why it is spent only when it is needed.
     */
    private static final double AIM_FOR_TORQUE = 0.6;
    /** How much of the last solve's shortfall is mixed into the aiming, as a fraction of the demand. */
    private static final double AIM_FOR_RESIDUAL = 0.5;
    /**
     * How much of the pull towards the point is given up while the hull cannot turn.
     *
     * <p>Some banks cannot hold a place and a heading at the same time: straight off a real ship, four
     * thrusters bolted to the walls, where both jobs ask the same thrusters for opposite things. The
     * first version of this law quietly chose the place, and the telemetry showed a hull two
     * centimetres off its point, dead level, with its heading thirty degrees out and a turning
     * shortfall of four hundred per cent. The order of business is: stay up, point the right way, be in
     * the right place - so when the turning is short, the pull towards the point is what is eased off,
     * and the lift and the turning keep the thrusters. A hull that drifts a little while it comes about
     * is a nuisance; one that turns itself into the ground is a wreck.
     */
    private static final double SPRING_EASING = 0.8;
    /** How long the easing takes to follow the turning shortfall, in seconds. */
    private static final double EASING_SECONDS = 0.5;

    /** Passes of the allocator each step, and how far each pass moves against the safe step. */
    private static final int SOLVE_PASSES = 60;
    private static final double SOLVE_STEP = 0.9;
    /**
     * How much of each step's answer the throttles actually move to it.
     *
     * <p>Nought would be a bank that never moves and one would be a bank that moves the whole way every
     * step, which is what the solve asks for and what makes a hull shiver: the answer at sixty hertz
     * flickers between neighbouring sets of thrusters, each of them a correct answer to the question,
     * and the ship is pushed by the differences. Two thirds is a lag of a couple of steps - a
     * thirtieth of a second, which no pilot can feel - and it takes the flicker out.
     */
    private static final double SOLVE_FRESHNESS = 0.35;
    /**
     * Rounds of aiming-then-solving each step: enough to settle, and free - a few hundred
     * multiplications a round against physics that is asking sixty times a second.
     */
    private static final int AIM_ROUNDS = 3;
    /** Watches the solve, one line a pass. For working on the solve itself, not for playing with. */
    public static boolean DEBUG_SOLVE = false;
    /**
     * A whisper of preference for keeping nozzles shut.
     *
     * <p>Thrusters that face each other can hold a hull exactly as well as thrusters that do not, and
     * without a tie-break the solve will happily open both and let them fight. This makes the
     * quietest answer the winning one.
     *
     * <p>How loud it is allowed to be was measured rather than guessed: the flight checks were run
     * against copies of this law with the constant set a thousand, ten thousand, a hundred thousand
     * and a million times larger. A thousand times is invisible; ten thousand times finds the same
     * throttles to four figures; a hundred thousand times has the bank answering two per cent light;
     * a million times reports a hull that cannot lift its own weight as level and loses the hover
     * altogether. At its present value it sits five orders of magnitude below anything measurable,
     * which is the room a tie-break should be given and no more.
     */
    private static final double SOLVE_TIDINESS = 1.0e-7;

    /**
     * How fast the measured gravity is allowed to follow what the body is actually doing.
     *
     * <p>Slow on purpose. The measurement is the backstop for a feed-forward that could not be read,
     * and it is only as good as the moment it was taken: a hull resting on the ground, leaning on a
     * wall, or being held by another controller all report an acceleration that has nothing to do
     * with gravity. Crawling towards an answer means those moments cannot drag it far, while the
     * integral takes care of whatever the feed-forward gets wrong in the meantime.
     */
    private static final double GRAVITY_TRACKING = 0.01;

    // ------------------------------------------------------------------ pieces

    /**
     * One thruster as the law sees it: a direction, a place to push from, and a size. The throttle
     * is kept between steps because the solve starts from it, which is what stops the answer from
     * flickering between two equally good sets of thrusters.
     */
    public static final class Nozzle {
        /** Unit thrust direction in the body's frame. */
        public final Vector3d direction = new Vector3d();
        /**
         * The direction it pushes when its throat is centred, which is where its hinge is bolted.
         * The same as {@link #direction} for a nozzle that cannot swing.
         */
        public final Vector3d mount = new Vector3d();
        /** Where it pushes, measured from the body's centre of mass, in the body's frame. */
        public final Vector3d arm = new Vector3d();
        /** Newtons it makes at full throttle. */
        public double maxThrust = SmallThrusterBlockEntity.MAX_THRUST;
        /** What it was last asked for. */
        public double throttle = 0.0;
        /** False while it is not attached to the same physics body any more. */
        public boolean attached = true;
        /** How far the throat may swing off its mount, in radians. Nought for a fixed nozzle. */
        public double gimbal;
        /**
         * The hinge the throat tilts up and down on, in the body's frame. Perpendicular to the
         * mount; the swing round the mount is the other half of the joint.
         */
        public final Vector3d pitchHinge = new Vector3d(1.0, 0.0, 0.0);
        /** Where the throat is aimed now: the mount swung by {@link #yaw} and {@link #pitch}. */
        public double yaw;
        public double pitch;
        /** Radians per second the aim is allowed to move at, so a hinge does not snap about. */
        public double slew = 4.0;
        /** Scratch, so aiming a bank every step does not litter. */
        private final Vector3d tangent = new Vector3d();
    }

    /** A reading of the body: the world as the hull sees it, and the hull as the world sees it. */
    public static final class State {
        /** Where the body is, in the world. */
        public final Vector3d position = new Vector3d();
        /** Where it is being held, in the world. */
        public final Vector3d target = new Vector3d();
        /** How fast it is going, in the world, blocks per second. */
        public final Vector3d velocity = new Vector3d();
        /** How fast it is turning, in the body's frame, radians per second. */
        public final Vector3d rate = new Vector3d();

        /**
         * The world's own three directions, each written in the body's frame - which is all the law
         * needs to know about how the hull is lying, and all it needs to turn an answer back into
         * the body's coordinates.
         */
        public final Vector3d east = new Vector3d();
        public final Vector3d up = new Vector3d();
        public final Vector3d south = new Vector3d();

        /** Where the nose should point, in the body's frame. */
        public final Vector3d heading = new Vector3d(0, 0, -1);

        /** Total mass, kilograms. */
        public double mass = 1.0;
        /** What gravity is here, blocks per second squared. Measured, not assumed. */
        public double gravity = GRAVITY_FALLBACK;
        /** The body's own inertia, so a torque turns into the spin it should. */
        public Matrix3dc inertia;
        /** How big the hull is, used to weigh torque against force in the solve. */
        public double span = 4.0;
        /**
         * How far the hull is from the attitude it is meant to be keeping, as an axis and an angle in
         * the hull's frame, in radians.
         *
         * <p>Which attitude that is, is not this law's business: it is measured by whoever reads the
         * body, and it is whatever the hull has settled at - never "upright", and never "where it took
         * off from" unless the hull has not moved since. All the law does with it is the same thing it
         * does with a drift: pull towards it, and brake.
         */
        public final Vector3d attitudeError = new Vector3d();
    }

    /** Which way the nose points in the body's own frame: forward is north, as the game has it. */
    private static final Vector3d FORWARD = new Vector3d(0.0, 0.0, -1.0);

    // ------------------------------------------------------------------ one law, one job

    /*
     * There is one way to fly a ship and this is it: the pilot's hands on the stick, the world's own
     * frame held underneath it, and damping on both the momentum and the spin.
     *
     * It used to be several: a hover that hung where it was armed, a star-ship mode that took orders,
     * and a set of objectives that could be layered on top of either - and the objectives existed
     * because the law had terms that fought each other (a hold that needed thrusters a turn also
     * needed, a position pull that stole torque from the attitude). None of that is true any more:
     * the force goes in at the centre of mass, so holding a place no longer turns the ship, and the
     * attitude is never driven anywhere, so it no longer competes for anything. What is left is one
     * job, and one job does not need a switchboard in front of it.
     */

    /**
     * What the pilot is asking for, each axis from -1 to 1.
     *
     * <p>Written in the hull's own directions, so a hull rolled onto its back is flown by the same
     * hands the same way: forward means towards the nose, upward means out of the deck, and the
     * rotation axes mean the way the ship turns rather than the way the world does. That is the whole
     * difference between flying a ship and aiming a camera.
     *
     * <p>The orders are held rather than fetched: the client sends a fresh set every other tick while
     * anything is held, and the core lets them go quiet if the talking stops, so a pilot who closes
     * the game mid-turn does not leave a ship turning for ever.
     */
    public static final class Pilot {
        /** Nose-wards, and the two the nose is not. */
        public double forward;
        /** To starboard, which is where a pilot's right hand is. */
        public double sideways;
        /** Out of the hull's own deck, so a hull on its back pushes towards the ground when asked up. */
        public double upward;
        /** Stick: positive is nose up. */
        public double pitch;
        /** Stick: positive is nose to the left. */
        public double yaw;
        /** Stick: positive is a left roll, the ship's port side going down. */
        public double roll;
        /** Whether the hull is to be brought level while this is held, because the pilot asked. */
        public boolean autoLevel;
        /** How long ago orders last arrived, in ticks, so silence can be told from a held stick. */
        public int sinceOrders;

        /** Everything back to centre, for when nobody is flying. */
        public void silence() {
            forward = 0.0;
            sideways = 0.0;
            upward = 0.0;
            pitch = 0.0;
            yaw = 0.0;
            roll = 0.0;
        }
    }

    private final Pilot pilot = new Pilot();

    /*
     * The knobs, as one indexed list, because that is how they arrive from a client: an index and a
     * number. Reading and writing them by index keeps the screen, the packet and the law in one order
     * that is written down once, here, instead of three times in three files.
     *
     * <p>The first five are the law's own gains. From {@link #TUNE_ATTITUDE_MODE} on they belong to
     * the attitude stabiliser - a mode and the two gains that go with it - which is the first of the
     * modules the pack's other flight controller builds out of separate blocks. It is folded into this
     * core instead, with a screen of its own, and its mode travels on the same indexed channel as a
     * gain because to the wire it is the same kind of thing: a number a client is asking to change.
     */
    public static final int TUNE_MOMENTUM = 0;
    public static final int TUNE_SPIN = 1;
    public static final int TUNE_HOVER = 2;
    public static final int TUNE_GRAVITY = 3;
    public static final int TUNE_TRIM = 4;
    /** The attitude stabiliser's mode: {@link #ATTITUDE_OFF} through {@link #ATTITUDE_HOLD}. */
    public static final int TUNE_ATTITUDE_MODE = 5;
    /** How hard the stabiliser pulls the hull towards the attitude it is keeping. */
    public static final int TUNE_ATTITUDE_KP = 6;
    /** How hard it damps the rolling as it gets there. */
    public static final int TUNE_ATTITUDE_KD = 7;
    public static final int TUNE_COUNT = 8;

    // what TUNE_ATTITUDE_MODE is allowed to be
    /** The stabiliser does nothing: the stick is the only thing that turns this hull. */
    public static final int ATTITUDE_OFF = 0;
    /** The stick's rate servo and nothing else: let go and the turning is damped out, wherever it was. */
    public static final int ATTITUDE_DAMP = 1;
    /** Damped, and brought level: the hull is pulled until its own up is the world's up. */
    public static final int ATTITUDE_LEVEL = 2;
    /** Damped, and held at the attitude it had when the stick was let go - yaw left alone. */
    public static final int ATTITUDE_HOLD = 3;

    /** The gains the stabiliser is built with: the pack's own weak preset, which is its default. */
    public static final double DEFAULT_ATTITUDE_KP = 5.0;
    public static final double DEFAULT_ATTITUDE_KD = 1.0;
    /** How far the two gains may be turned up. The envelope limiter still has the last word. */
    public static final double MOST_ATTITUDE_GAIN = 50.0;
    public static final double MOST_ATTITUDE_DAMPING = 20.0;

    /**
     * The name each knob is saved under, in the same order as the indices above.
     *
     * <p>Kept here beside the indices and not in the block entity that writes them, because those two
     * have to agree and they very nearly did not: a fifth knob was added, the count went to five, and
     * the name list stayed at four - so the first chunk sent after a core loaded walked off the end of
     * it and took the server down with it. The offline suite cannot reach a block entity's NBT, so the
     * one place that can check them against each other is a test here, and it does:
     * {@code theKnobNamesMatchTheKnobs}.
     */
    public static final String[] TUNE_KEYS = {
            "TuneMomentum", "TuneSpin", "TuneHover", "TuneGravity", "TuneTrim",
            "TuneAttitudeMode", "TuneAttitudeKp", "TuneAttitudeKd"};

    /** The knobs shown on the core's own screen. The rest belong to a module's screen. */
    public static final int TUNE_BASIC_COUNT = 5;

    /**
     * Which screen a knob is shown on: the core's own, or the attitude stabiliser's.
     *
     * <p>Both screens read the same indexed list, so a module's knobs do not need a channel of their
     * own to reach a client - only a way of saying which of them belong where.
     *
     * @return 0 for the core's own screen, 1 for the attitude stabiliser's
     */
    public static int tuneScreen(int index) {
        return index <= TUNE_TRIM ? 0 : 1;
    }

    /** How much one press of a button moves each knob. Fine on purpose: a coarse step overshoots. */
    public static double tuneStep(int index) {
        return switch (index) {
            case TUNE_GRAVITY -> 0.002;
            case TUNE_HOVER -> 0.02;
            case TUNE_ATTITUDE_MODE -> 1.0;
            case TUNE_ATTITUDE_KP -> 0.5;
            case TUNE_ATTITUDE_KD -> 0.2;
            default -> 0.05;
        };
    }

    public double tune(int index) {
        return switch (index) {
            case TUNE_SPIN -> spinDamping;
            case TUNE_HOVER -> hoverGain;
            case TUNE_GRAVITY -> gravityGain;
            case TUNE_TRIM -> trimGain;
            case TUNE_ATTITUDE_MODE -> attitudeMode;
            case TUNE_ATTITUDE_KP -> attitudeKp;
            case TUNE_ATTITUDE_KD -> attitudeKd;
            default -> momentum;
        };
    }

    /** Sets one knob, clamped to what it is allowed to be. Returns what it ended up as. */
    public double setTune(int index, double value) {
        double clamped = switch (index) {
            case TUNE_SPIN -> clamp(value, 0.0, MOST);
            case TUNE_HOVER -> clamp(value, 0.0, MOST);
            case TUNE_GRAVITY -> clamp(value, LEAST_GRAVITY, MOST_GRAVITY);
            case TUNE_ATTITUDE_MODE -> clamp(Math.rint(value), ATTITUDE_OFF, ATTITUDE_HOLD);
            case TUNE_ATTITUDE_KP -> clamp(value, 0.0, MOST_ATTITUDE_GAIN);
            case TUNE_ATTITUDE_KD -> clamp(value, 0.0, MOST_ATTITUDE_DAMPING);
            default -> clamp(value, 0.0, MOST);
        };
        switch (index) {
            case TUNE_SPIN -> spinDamping = clamped;
            case TUNE_HOVER -> hoverGain = clamped;
            case TUNE_GRAVITY -> gravityGain = clamped;
            case TUNE_TRIM -> trimGain = clamped;
            case TUNE_ATTITUDE_MODE -> attitudeMode = (int) clamped;
            case TUNE_ATTITUDE_KP -> attitudeKp = clamped;
            case TUNE_ATTITUDE_KD -> attitudeKd = clamped;
            default -> momentum = clamped;
        }
        return clamped;
    }

    /** Puts all of them back to as-built: the gains, and the stabiliser a captain gets unasked. */
    public void resetTuning() {
        momentum = 1.0;
        spinDamping = 1.0;
        hoverGain = 1.0;
        gravityGain = 1.0;
        trimGain = 1.0;
        attitudeMode = ATTITUDE_LEVEL;
        attitudeKp = DEFAULT_ATTITUDE_KP;
        attitudeKd = DEFAULT_ATTITUDE_KD;
    }

    public Pilot pilot() {
        return pilot;
    }


    // ------------------------------------------------------------------ state

    private final List<Nozzle> nozzles = new ArrayList<>();
    private final State state = new State();
    private final double[] demand = new double[6];
    private double[] throttles = new double[0];
    private double[] contributions = new double[0];
    private final double[] residual = new double[6];
    private final Vector3d scratch = new Vector3d();
    private final Vector3d spin = new Vector3d();
    /** The drift in the hull's own axes, and the axis a hull is brought level about. */
    private final Vector3d drift = new Vector3d();
    /** The spin as far as the damping is concerned: the reading, clamped to something believable. */
    private final Vector3d rateRead = new Vector3d();
    /** The turn being asked for, and the direction a nozzle turns the hull best along. */
    private final Vector3d twist = new Vector3d();
    /**
     * What the last solve asked for and did not get, as vectors, in the hull's frame.
     *
     * <p>This is what the aiming reads: thrust is pointed at the shove that is still missing and leaned
     * towards the turning that is still missing, which is the first step of the direction gradient a
     * joint solve would take over the same problem - and taking it between solves, with the residuals
     * the last one left, amounts to the same thing at a sixtieth of a second's lag. A demand that has
     * been answered has no residual and nothing to lean for, which is how a bank that is doing its job
     * keeps its throats pointed where they do the most good.
     */
    private final Vector3d forceLeft = new Vector3d();
    private final Vector3d torqueLeft = new Vector3d();
    /** What the bank actually pushed with last step, six components in the hull's frame. */
    private final double[] achieved = new double[6];
    /** Scratch for a hinge that had to be worked out rather than read. */
    private final Vector3d hingeWork = new Vector3d();
    private final Vector3d headingAxis = new Vector3d();
    /** Where a throat's tilt lands before it is turned round its mount, and the turn itself. */
    private final Vector3d tilted = new Vector3d();
    private final org.joml.Quaterniond turn = new org.joml.Quaterniond();
    private final Vector3d force = new Vector3d();
    private final Vector3d torque = new Vector3d();
    /*
     * A starboard axis used to sit here, for the levelling loop to correct about. The stabiliser takes
     * its axis from the hull's own up against the up it is keeping now, so what a hull's starboard is
     * no longer has to be worked out.
     */
    /** What the pilot's flight assists are asking for, kept apart from what the pilot is asking for. */
    private final Vector3d assist = new Vector3d();
    /** The drift the velocity loop has wound up, in the world's frame, for the trim it applies. */
    private final Vector3d windup = new Vector3d();
    /** The spin the stabiliser is taking out, kept apart from the spin the pilot is asking for. */
    private final Vector3d damp = new Vector3d();
    private final double[] powerVector = new double[6];
    private final double[] powerNext = new double[6];
    private final Vector3d askedTorque = new Vector3d();
    private final Vector3d askedForce = new Vector3d();
    private double verticalAccel;
    private double unmet = 1.0;
    private double unmetForce = 1.0;
    private double unmetTorque = 1.0;

    public List<Nozzle> nozzles() {
        return nozzles;
    }

    public State state() {
        return state;
    }

    /** What each thruster was told last, by index into {@link #nozzles()}. */
    public double throttle(int index) {
        return index >= 0 && index < throttles.length ? throttles[index] : 0.0;
    }

    /** How hard the thrusters are working on average, 0 to 1. */
    public double saturation() {
        if (throttles.length == 0) {
            return 0.0;
        }
        double sum = 0.0;
        for (double t : throttles) {
            sum += t;
        }
        return sum / throttles.length;
    }

    /**
     * How much of the demand the thrusters fell short of, as a fraction of it. Near zero means they
     * are doing exactly as they are told, which is the only time their behaviour says anything
     * about gravity.
     */
    public double unmet() {
        return unmet;
    }

    /**
     * How much of the shove, and how much of the turning, was beyond the bank.
     *
     * <p>Kept apart because one number cannot say which: a hull that cannot turn can report the same
     * total as a hull that cannot push, and those are opposite faults with opposite answers - one
     * wants thrusters further out, the other wants thrusters facing another way.
     */
    public double unmetForce() {
        return unmetForce;
    }

    public double unmetTorque() {
        return unmetTorque;
    }

    /** The upward acceleration the law asked for last step, in blocks per second squared. */
    public double demandedVerticalAccel() {
        return verticalAccel;
    }

    /** The torque the law asked for last step, in the body's frame. */
    public Vector3d demandedTorque() {
        return askedTorque;
    }

    /** The force the law asked for last step, in the body's frame. */
    public Vector3d demandedForce() {
        return askedForce;
    }

    /** Forgets everything learned about the world, for when a core is armed afresh. */
    public void reset() {
        state.gravity = GRAVITY_FALLBACK;
        // a trim wound up about a ship that has since been picked up and put down elsewhere is a trim
        // for a wind that is not there any more: it would push the freshly armed ship off its mark
        windup.set(0.0, 0.0, 0.0);
    }

    /**
     * Whether anything wired up can push the hull along the given world direction, which is handed
     * over as that direction written in the body's own frame.
     *
     * <p>This is the difference between a flight law that is not working and a bank of thrusters that
     * cannot do the job at all: a nozzle only ever pushes one way.
     */
    public boolean canPush(Vector3d worldDirection) {
        for (Nozzle nozzle : nozzles) {
            if (nozzle.attached && nozzle.direction.dot(worldDirection) > 0.3) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the hull can be held up: something points nearly enough along the world's up.
     *
     * <p>Nearly enough, and not merely upwards at all. A nozzle pointed sixty-seven degrees off
     * vertical does push upwards - by a third of what it pushes sideways - and a hull with a bank of
     * those cannot be held in the air by it, because every newton of lift arrives with three newtons
     * of shove and a turning moment that nothing on board can answer. The flight law refuses, and it
     * is right to; the fault is the mounting, and this is what says so.
     */
    private static final double LIFTING_ENOUGH = 0.7;

    public boolean canLift() {
        // how far off the vertical a throat may point and still count as lifting the hull
        double room = Math.acos(LIFTING_ENOUGH);
        for (Nozzle nozzle : nozzles) {
            if (!nozzle.attached || nozzle.mount.lengthSquared() < 1.0e-9) {
                continue;
            }
            // what matters is not where the throat is bolted but where it can be pointed: a hinge that
            // reaches far enough makes the mounting stop mattering, and a hinge that does not is the
            // whole reason this check exists
            double toTheSky = Math.acos(Math.max(-1.0, Math.min(1.0, nozzle.mount.dot(state.up))));
            if (toTheSky <= nozzle.gimbal + room) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the hull can be brought level: something on it can make a torque about the world's
     * horizontal, which is the only kind of torque that rights a ship.
     *
     * <p>Reasoned about the same way as the sideways push, and for the same reason. A bank of
     * thrusters all standing in a line, or all leaning on one another, can shove a hull about and
     * still not roll it, and a hull that cannot roll can never be brought upright however clever the
     * arithmetic is - which is worth being able to see, because "it will not steady itself" and "it
     * cannot be steadied" are the same sentence from the deck.
     */
    public boolean canLevel() {
        List<Double> headings = new ArrayList<>();
        for (Nozzle nozzle : nozzles) {
            if (!nozzle.attached) {
                continue;
            }
            // the turning a nozzle can make: its arm crossed with the way it pushes
            scratch.set(nozzle.arm).cross(nozzle.direction);
            // and the part of that which rights the hull rather than spinning it about the world's up
            double upwards = scratch.dot(state.up);
            scratch.fma(-upwards, state.up);
            double flatEast = scratch.dot(state.east);
            double flatSouth = scratch.dot(state.south);
            if (Math.hypot(flatEast, flatSouth) > 0.3) {
                headings.add(Math.atan2(flatEast, flatSouth));
            }
        }
        return spansMoreThanHalfATurn(headings);
    }

    /**
     * Whether the hull can be held in place: the sideways pushes it has must not all lean the same
     * way.
     *
     * <p>A hull whose flat-way nozzles all point east can be pushed east and never west, so it can
     * keep a heading but never a position, and no arithmetic will find the direction that is missing.
     * The test is whether they leave a gap of half a turn or more between them: if they do, then
     * everything on the hull that can shove sideways shoves it the same way round, and the other
     * side is helpless. Two nozzles facing exactly opposite each other fail it too, which is right -
     * between them they can hold a line but not a spot.
     */
    public boolean canHoldStation() {
        List<Double> headings = new ArrayList<>();
        for (Nozzle nozzle : nozzles) {
            if (!nozzle.attached) {
                continue;
            }
            double flatEast = nozzle.direction.dot(state.east);
            double flatSouth = nozzle.direction.dot(state.south);
            if (Math.hypot(flatEast, flatSouth) > 0.3) {
                headings.add(Math.atan2(flatEast, flatSouth));
            }
        }
        return spansMoreThanHalfATurn(headings);
    }

    /**
     * Whether anything on the hull can turn its nose: a turning about the hull's own up, which needs a
     * push that is not along the hull's own up.
     *
     * <p>Worth knowing before flying, and not knowable from the deck: a bank of upward thrusters
     * hovers, rolls and pitches and cannot yaw at all, so a ship built only of those can be held in
     * the air but never pointed. The heading will drift and nothing can bring it back, and the readout
     * that says so is the only warning there is.
     */
    public boolean canYaw() {
        for (Nozzle nozzle : nozzles) {
            if (!nozzle.attached) {
                continue;
            }
            scratch.set(nozzle.arm).cross(nozzle.direction);
            double aboutTheUp = scratch.dot(state.up);
            double upright = scratch.lengthSquared() - aboutTheUp * aboutTheUp;
            if (upright > 0.05) {
                return true;
            }
        }
        return false;
    }

    /** No nozzle anywhere can push the hull up enough to hold its weight. */
    public static final int CANNOT_LIFT = 1;
    /** No nozzle can make a torque about some axis, so the attitude damping has nothing to work with. */
    public static final int CANNOT_TURN = 2;
    /** Nothing can push sideways, so the ship cannot be stopped or held in the horizontal. */
    public static final int CANNOT_HOLD = 4;

    /**
     * What this bank of thrusters cannot do, as bits, for whoever is arming it.
     *
     * <p>Geometry, not tuning: no gain turns a hull about an axis its thrusters cannot make a torque
     * about, and none holds up a ship whose nozzles all face sideways. The three faults look identical
     * from the deck - a ship that will not settle - and they have three different fixes, which is why
     * they are worked out here and named one at a time.
     */
    public int cannotDo() {
        int missing = 0;
        if (!canLift()) {
            missing |= CANNOT_LIFT;
        }
        if (!canHoldStation()) {
            missing |= CANNOT_HOLD;
        }
        if (torqueRank() < 3) {
            missing |= CANNOT_TURN;
        }
        return missing;
    }

    /**
     * How many axes the bank can turn the hull about on its own: the rank of the arms, nought to three.
     *
     * <p>The arms of a bank that all lie along one line - one thruster, or two whose line runs through
     * the centre of mass - span one dimension, and such a hull rolls and never yaws. Three arms off any
     * line span two, which turns about any axis in a plane; three off any plane span three.
     */
    public int torqueRank() {
        java.util.List<Vector3d> arms = new ArrayList<>();
        for (Nozzle nozzle : nozzles) {
            if (nozzle.attached && nozzle.arm.lengthSquared() > 1.0e-9) {
                arms.add(new Vector3d(nozzle.arm).normalize());
            }
        }
        java.util.List<Vector3d> basis = new ArrayList<>();
        for (Vector3d arm : arms) {
            Vector3d residual = new Vector3d(arm);
            for (Vector3d known : basis) {
                residual.fma(-residual.dot(known), known);
            }
            if (residual.length() > 0.1) {
                basis.add(residual.normalize());
            }
        }
        return basis.size();
    }

    /**
     * Whether the directions listed go all the way round, rather than all leaning one way.
     *
     * <p>The test is whether they leave a gap of half a turn or more between them: if they do, then
     * everything on the hull that can push in that plane pushes it the same way round, and the other
     * side is helpless. Two headings exactly opposite fail it too, which is right - between them they
     * can hold a line but not a spot.
     */
    private static boolean spansMoreThanHalfATurn(List<Double> headings) {
        if (headings.size() < 2) {
            return false;
        }
        java.util.Collections.sort(headings);
        double widest = headings.get(0) + 2.0 * Math.PI - headings.get(headings.size() - 1);
        for (int i = 1; i < headings.size(); i++) {
            widest = Math.max(widest, headings.get(i) - headings.get(i - 1));
        }
        return widest < Math.PI;
    }

    /**
     * Where a hull going this fast should be holding.
     *
     * <p>While it is being thrown, shoved or simply falling, the place to hold follows it: it has not
     * stopped yet, and dragging it back towards where it was thrown from is not what throwing it
     * meant. The moment it is slow enough the place stops moving and the hover settles the hull onto
     * it - which is the whole of "it stops and hangs".
     *
     * <p>And when it stops moving it is put where the hull is going to stop, not where the hull
     * happens to be. A ship still doing half a block a second when the place freezes under it would
     * otherwise be flown to a point it has already passed and hauled back to it, which is felt as a
     * yank at exactly the moment the pilot has let go and expects the ship to be settling. The place
     * is therefore put one braking distance ahead, where the hull coasts to a standstill of its own
     * accord - the same trick, and the same braking rate, as the pack's other flight controller uses.
     *
     * <p>The follow is a lag whose rate is proportional to the speed, not a switch at a threshold. A
     * switch is what a chasing ship does: crossing it one way starts the place running away, crossing
     * it back drops the place where it stands, and a hull on the line is dragged and released and
     * dragged again, which reads as a ship that will not settle. Proportional, the follow fades to
     * nothing exactly as the hull slows down, and there is no line to be on.
     *
     * @return whether the place is following the hull rather than being held, so that the moment it
     *     stops moving can be noticed and logged by whoever is keeping the place
     */
    public static boolean placeToHold(Vector3d position, Vector3d velocity, Vector3d current,
                                      Vector3d dest, double timeStep) {
        double speed = velocity.length();
        if (speed <= HOLD_FOLLOW_SPEED) {
            dest.set(current);
            return false;
        }
        double rate = Math.min(1.0, speed / HOLD_FOLLOW_SPEED) * HOLD_FOLLOW_RATE * timeStep;
        dest.lerp(position, Math.min(1.0, rate));
        return true;
    }

    /**
     * Where a hull moving like this is going to come to rest, given how hard it can brake.
     *
     * <p>One half v squared over a, along the way it is already going: the place to hold is put here
     * when a hull is slow enough to keep a place but still moving, so that the ship coasts to a stop
     * on its own rather than being flown past the point and then pulled back to it. The braking rate is
     * deliberately less than the thrusters can achieve, so the guess errs towards stopping short.
     *
     * <p>The height is left where the hull is, and that is not an oversight. This forecast belongs to
     * the two horizontal springs - the one in the place hold, and the release brake that keeps a
     * thrown ship from coming back at the thrower - because both of them are springs towards a point
     * and both of them yank if the point is put behind a hull that is still moving. The height is not
     * a spring: it is the two-loop cascade, whose inner loop is a rate controller and which parks
     * exactly where it is told. Handing that loop a setpoint placed one braking distance above the
     * hull does not stop a yank - it *is* the yank, and worse, it is a loop: the hull climbs to the
     * forecast, the forecast is put further up, and the ship walks into the sky at a walk. A captain
     * watching a hull climb away on its own with nothing touching the controls is looking at that
     * mistake.
     *
     * @param brake how hard the hull is expected to be able to slow down, in blocks per second squared
     */
    public static Vector3d stoppingPoint(Vector3d position, Vector3d velocity, double brake,
                                         Vector3d dest) {
        if (!(brake > 1.0e-6)) {
            return dest.set(position);
        }
        dest.set(velocity.x, 0.0, velocity.z);
        double speed = dest.length();
        if (!(speed > 1.0e-6)) {
            return dest.set(position);
        }
        return dest.mul(speed / (2.0 * brake)).add(position.x, position.y, position.z);
    }

    /** How quickly the place catches the hull up once the hull is moving faster than the threshold. */
    private static final double HOLD_FOLLOW_RATE = 6.0;
    // ------------------------------------------------------------------ the law

    /**
     * Turns what the body is doing into what each thruster should do. Leaves the answer in the
     * nozzles and in {@link #throttle(int)}.
     *
     * @param timeStep how long the step being asked about lasts, in seconds
     */
    public void drive(double timeStep) {
        flyByStick(timeStep);

        // A torque and a force cannot be added up until they are in the same currency, so torque is
        // measured in units of a push at the edge of the hull: a nozzle out at the rim is then worth
        // as much in the solve as one shoving the hull along. Both sides divide by the same length,
        // and getting this wrong on one side only leaves the hull being rolled four times too hard.
        //
        // Both sides then carry the same extra weight on the turning, which makes the solve care more
        // about it without changing what the shortfall readout says: the demand and the contribution
        // are scaled together, so their ratio - which is what unmet torque is - comes out the same.
        double span = Math.max(1.0, state.span);
        demand[3] = torque.x / span;
        demand[4] = torque.y / span;
        demand[5] = torque.z / span;

        if (nozzles.isEmpty()) {
            return;
        }
        /*
         * A hull in the middle of coming apart can hand down a demand that is not a number, and a
         * force that is not a number does not fail quietly: the physics engine writes it into the
         * body and it stays there, which leaves a ship that will not answer the controls at all and
         * looks for all the world like a broken flight law. So the demand is checked before it is
         * solved for, and a bad one is dropped rather than passed on.
         */
        if (!isFinite(demand)) {
            java.util.Arrays.fill(demand, 0.0);
            java.util.Arrays.fill(throttles, 0.0);
            for (Nozzle nozzle : nozzles) {
                nozzle.throttle = 0.0;
            }
            unmet = 1.0;
            unmetForce = 1.0;
            unmetTorque = 1.0;
            return;
        }
        if (throttles.length != nozzles.size()) {
            throttles = new double[nozzles.size()];
            contributions = new double[nozzles.size() * 6];
        }
        // warm start from last time, before any of the rounds
        for (int i = 0; i < nozzles.size(); i++) {
            throttles[i] = Math.max(0.0, Math.min(1.0, nozzles.get(i).throttle));
        }
        /*
         * The rounds. Each aims the throats using what the last solve could not deliver, then works
         * out the thrusts that answer that aiming - the cascade the pack's other flight controller
         * calls a constrained MIMO optimisation, and the reason four vectoring thrusters can hold a
         * place, a height and an attitude at once. Aiming once and solving once, which is what this
         * did before, leaves every throat aimed by a guess the solve is never allowed to argue with.
         */
        for (int round = 0; round < AIM_ROUNDS; round++) {
            aimNozzles(timeStep / AIM_ROUNDS);
            for (int i = 0; i < nozzles.size(); i++) {
            Nozzle nozzle = nozzles.get(i);
            /*
             * A throat swung off its mount does not push as hard as one that is centred, and the loss
             * goes as the square of the cosine of the swing - the same fall-off this pack's other
             * ship systems use for a vectoring engine. The allocator has to carry that number or it
             * will spend its answer on a lean it cannot afford and report the difference as a
             * mystery: what the hull is promised and what the engine delivers have to be one number.
             */
            double size = nozzle.attached
                    ? nozzle.maxThrust * efficiency(nozzle.mount, nozzle.direction) : 0.0;
            int at = i * 6;
            contributions[at] = nozzle.direction.x * size;
            contributions[at + 1] = nozzle.direction.y * size;
            contributions[at + 2] = nozzle.direction.z * size;
            // a push that is off centre also turns the hull: the same r x F the physics engine works out
            contributions[at + 3] = (nozzle.arm.y * nozzle.direction.z
                    - nozzle.arm.z * nozzle.direction.y) * size / span;
            contributions[at + 4] = (nozzle.arm.z * nozzle.direction.x
                    - nozzle.arm.x * nozzle.direction.z) * size / span;
            contributions[at + 5] = (nozzle.arm.x * nozzle.direction.y
                    - nozzle.arm.y * nozzle.direction.x) * size / span;
            // (the throttles were warm-started before the rounds; the solve below refines them)
        }

        // The step has to be measured against how much the whole bank can move the hull, not against
        // one nozzle. Scaling each nozzle by its own size looks right and diverges: a pair of
        // opposed nozzles both look worth opening, so they open together, cancel out, and open again.
        //
        // What it is measured against is the trace of the system, which is the sum of every nozzle's
        // own squared size. That is always at least as large as the largest eigenvalue a step has to
        // stay under, and it costs nothing to work out - where estimating the eigenvalue itself is
        // both dearer and, when the estimate comes out low, a step that is too long. Too long does
        // not fail loudly: the throttles just stop climbing and settle somewhere short, which looks
        // exactly like a ship that cannot lift itself.
        //
        // The other way to make a step safe is to take it along the normalised gradient by a fixed
        // amount, which is what this pack's other flight controller does; stepping that way here was
        // measured against a light hull's steady demand and is worse. A quarter of a throttle a pass
        // slams the nozzles between nought and one and leaves the bank pushing a hundred times what
        // was asked; even shrunk to the equivalent of that controller's quarter of a newton it
        // settles one per cent light instead of exact. A fixed step is only safe when the thing being
        // stepped is a size of thruster, and here it is a fraction of one.
        double tidy = SOLVE_TIDINESS * trace();
        double curvature = trace() + 6.0 * tidy;
        double step = curvature > 1.0e-9 ? SOLVE_STEP / curvature : 0.0;

        double[] demand = this.demand;
        for (int pass = 0; pass < SOLVE_PASSES; pass++) {
            System.arraycopy(demand, 0, residual, 0, 6);
            for (int i = 0; i < nozzles.size(); i++) {
                double throttle = throttles[i];
                if (throttle == 0.0) {
                    continue;
                }
                int at = i * 6;
                for (int j = 0; j < 6; j++) {
                    residual[j] -= throttle * contributions[at + j];
                }
            }
            if (DEBUG_SOLVE) {
                System.out.println("   pass " + pass + " u=" + java.util.Arrays.toString(throttles)
                        + " r=" + java.util.Arrays.toString(residual)
                        + " step=" + step + " tidy=" + tidy);
            }
            for (int i = 0; i < nozzles.size(); i++) {
                int at = i * 6;
                double gradient = 0.0;
                for (int j = 0; j < 6; j++) {
                    gradient += contributions[at + j] * residual[j];
                }
                gradient -= tidy * throttles[i];
                throttles[i] = clamp(throttles[i] + step * gradient);
            }
        }
        for (int i = 0; i < nozzles.size(); i++) {
            // warm start from last time, throttled: the solve runs many times a second and a bank that
            // answers each pass exactly is a bank that shivers, because two answers a whisker apart
            // look identical to the eye and completely different to the physics engine
            FlightControl.Nozzle nozzle = nozzles.get(i);
            double solved = clamp(throttles[i]);
            throttles[i] = nozzle.throttle + (solved - nozzle.throttle) * SOLVE_FRESHNESS;
            nozzle.throttle = throttles[i];
        }
        }

        // how far short of the demand the thrusters fell, against how much was asked for, kept apart
        // for the three ways a hull is shoved and the three ways it is turned
        double asked = 0.0;
        double missing = 0.0;
        double askedForce = 0.0;
        double missingForce = 0.0;
        double askedTorque = 0.0;
        double missingTorque = 0.0;
        for (int j = 0; j < 6; j++) {
            double got = 0.0;
            for (int i = 0; i < nozzles.size(); i++) {
                got += throttles[i] * contributions[i * 6 + j];
            }
            achieved[j] = got;
            double lost = Math.abs(demand[j] - got);
            missing += lost;
            asked += Math.abs(demand[j]);
            if (j < 3) {
                missingForce += lost;
                askedForce += Math.abs(demand[j]);
            } else {
                missingTorque += lost;
                askedTorque += Math.abs(demand[j]);
            }
        }
        // and the residuals themselves, as vectors, for the aiming of the step after this one
        forceLeft.set(demand[0] - achieved[0], demand[1] - achieved[1], demand[2] - achieved[2]);
        torqueLeft.set(demand[3] - achieved[3], demand[4] - achieved[4], demand[5] - achieved[5]);
        unmet = asked < 1.0e-9 ? 0.0 : missing / asked;
        unmetForce = askedForce < 1.0e-9 ? 0.0 : missingForce / askedForce;
        unmetTorque = askedTorque < 1.0e-9 ? 0.0 : missingTorque / askedTorque;
    }

    /**
     * The other way of flying a hull: a pilot's hands instead of a point to hold.
     *
     * <p>Three things are asked for at once. The translation stick asks for an acceleration in the
     * hull's own directions, so the answer comes out the same however the ship is lying. The rotation
     * stick asks for a spin, and the spin the hull already has is braked out of that answer, which is
     * what makes a stick a rate control rather than a fire-and-forget one. And if the hull is coupled
     * - which it is by default, and which is the difference between a ship and a dropped stone -
     * gravity is cancelled and the drift is braked.
     *
     * <p>The braking is in the hull's own axes and not the world's, which is the difference between
     * flying and aiming: a hull slipping sideways has that slip taken out of it, while a hull that has
     * just been turned to face a new way does not find itself being braked towards the way it used to
     * point. It is the same sum by which the hover law turns its force into the hull's coordinates,
     * read the other way round.
     *
     * <p>Nothing here is clamped. The hover law clamps what it asks for because a hull being held
     * still should not jump; a pilot asking for more than the engines have should be told so by the
     * shortfall readout and the throttles, which is what those are for.
     */
    private void flyByStick(double timeStep) {
        State s = state;
        // the velocity, in the hull's own axes, which is the frame the loops work in
        drift.set(s.east).mul(s.velocity.x).fma(s.velocity.y, s.up).fma(s.velocity.z, s.south);
        /*
         * The translation channel, as the pack's other controller has it: the stick asks for a
         * *velocity* in the hull's own directions, and the loop drives the hull's velocity towards it.
         * What the ship is doing relative to what it was asked for is the error, its integral takes out a
         * steady push, and gravity is cancelled straight in - so the loop is only ever working on the
         * difference and never on the weight of the ship.
         *
         * Q/E and the arrows are not in here at all: the height is the altitude term's business, and the
         * stick's up and down move the ship along its own deck normal, which for a hull flown the right
         * way up is the way up and for one on its back is the way down. That is the difference between a
         * ship and a camera, and it is the pack's own reading of a translation stick.
         */
        // the trim, wound up only while the thrusters are answering and forgotten while the pilot is
        // asking for something - a shove being flown is not a drift to be trimmed out
        boolean thrusting = pilot.sideways != 0.0 || pilot.forward != 0.0 || pilot.upward != 0.0;
        // the error is the velocity the hull should have less the one it has, in the hull's own axes
        double wantedSideways = pilot.sideways * STICK_SPEED - drift.x;
        double wantedAhead = -pilot.forward * STICK_SPEED - drift.z;
        if (!thrusting && unmet < WINDING_ALLOWED) {
            // the integral is of the *error*, so that it takes out a steady push rather than adding to
            // it: integrating the velocity itself and adding that is a loop that drives the ship along
            // as fast as it is already going, which is a runaway with a polite face on it
            windup.x += wantedSideways * timeStep;
            windup.z += wantedAhead * timeStep;
        } else {
            windup.set(0.0, 0.0, 0.0);
        }
        clampLength(windup, LIN_I_MAX);
        force.set(
                LIN_KP * momentum * wantedSideways + LIN_KI * trimGain * windup.x,
                0.0,
                LIN_KP * momentum * wantedAhead + LIN_KI * trimGain * windup.z);
        // the height: the altitude PD on top of an exact gravity feed-forward, both along the world's up
        double altitude = 0.0;
        if (s.target.y != 0.0 || s.position.y != 0.0) {
            altitude = ALTITUDE_KP * hoverGain * (s.target.y - s.position.y)
                    - ALTITUDE_KD * hoverGain * s.velocity.y;
        }
        // the pilot's up and down on the stick is a rate to climb at, which is the same altitude term's
        // business: it moves the height being held rather than shoving the hull along its own axis
        altitude += STICK_CLIMB * pilot.upward;
        double up = s.gravity * gravityGain * HOVER_SCALE + altitude;
        verticalAccel = up;
        force.fma(up, s.up);
        // what a stick asks for is an acceleration, and what the solve deals in is newtons
        force.mul(Math.max(0.0, s.mass));
        askedForce.set(force);
        demand[0] = force.x;
        demand[1] = force.y;
        demand[2] = force.z;

        /*
         * The rotation channel: the stick asks for a *rate*, and a servo holds that rate.
         *
         * This is the pack's own arrangement and it is the reason its ships feel steadier than this one
         * did: a stick that asks for a rate is a stick whose centre means "do not turn", so letting go
         * stops the ship rather than leaving it turning at whatever the last shove had built up. And the
         * servo's answer goes through the envelope limiter, which refuses any acceleration that could
         * carry the rate past what was asked for inside a quarter of a second - so the ship arrives at
         * the rate and stays there instead of overshooting and hunting.
         *
         * Nothing here aims the ship. The only thing that ever turns a hull towards an attitude is the
         * pilot's own levelling key, and that is a control rather than a stabiliser.
         */
        boolean stickHeld = pilot.pitch != 0.0 || pilot.yaw != 0.0 || pilot.roll != 0.0;
        spin.set(pilot.pitch, pilot.yaw, pilot.roll).mul(STICK_RATE);
        Vector3d wantedRate = spin;
        Vector3d turning = believableRate();
        double alphaX = RATE_KP * spinDamping * (wantedRate.x - turning.x);
        double alphaY = RATE_KP * spinDamping * (wantedRate.y - turning.y);
        double alphaZ = RATE_KP * spinDamping * (wantedRate.z - turning.z);
        // the key overrides the setting while it is held, so a captain can grab level flight back
        // without going through the screen - and lets go of it to return to whatever the mode is
        int stabiliser = pilot.autoLevel ? ATTITUDE_LEVEL : attitudeMode;
        if (stabiliser == ATTITUDE_OFF) {
            // the stick is the only thing that turns this hull: no servo and nothing to keep
            alphaX = 0.0;
            alphaY = 0.0;
            alphaZ = 0.0;
        } else if (stabiliser != ATTITUDE_DAMP) {
            /*
             * An aimed mode. Both of them come to the same arithmetic - one axis to turn about and the
             * angle left to it - and differ only in the up being kept: the world's, or the one the
             * stick was let go at.
             *
             * <p>The axis is the hull's own up crossed with the up being kept, which is the shortest
             * turn from where it is to where it should be. Crossing the two rather than projecting
             * onto one of them is the whole of "both axes": a hull that is nose down is corrected
             * about its pitch axis and one that is rolled is corrected about its roll axis, where an
             * axis taken from the world's up alone would only ever see the roll.
             */
            if (stabiliser == ATTITUDE_HOLD) {
                if (stickHeld || !haveHeldUp) {
                    heldUp.set(s.up);
                    haveHeldUp = true;
                }
            } else {
                haveHeldUp = false;
            }
            Vector3d keeping = stabiliser == ATTITUDE_HOLD ? heldUp : UP_IN_BODY;
            levelling.set(s.up).cross(keeping);
            double tilt = Math.acos(clamp(s.up.dot(keeping), -1.0, 1.0));
            if (levelling.lengthSquared() > 1.0e-12 && tilt > ATTITUDE_DEADBAND) {
                levelling.normalize();
                double rateAboutAxis = levelling.dot(turning);
                double pull = FlightEnvelope.limitBank(
                        attitudeKp * tilt - attitudeKd * rateAboutAxis, tilt, rateAboutAxis,
                        ATTITUDE_BANK, MAX_ANGULAR_ACCEL, MAX_ANGULAR_ACCEL, timeStep);
                alphaX += pull * levelling.x;
                alphaY += pull * levelling.y;
                alphaZ += pull * levelling.z;
            }
        }
        // and the limiter on the whole of it: no demand that could overshoot the rate asked for
        double wantedLength = wantedRate.length();
        double sign = alphaX * wantedRate.x + alphaY * wantedRate.y + alphaZ * wantedRate.z;
        if (wantedLength > 1.0e-9 && sign >= 0.0) {
            double along = FlightEnvelope.limitRate(
                    Math.sqrt(alphaX * alphaX + alphaY * alphaY + alphaZ * alphaZ),
                    turning.dot(new Vector3d(wantedRate).normalize()), wantedLength, timeStep);
            double size = Math.sqrt(alphaX * alphaX + alphaY * alphaY + alphaZ * alphaZ);
            if (size > along && size > 1.0e-12) {
                double share = along / size;
                alphaX *= share;
                alphaY *= share;
                alphaZ *= share;
            }
        }
        spin.set(alphaX, alphaY, alphaZ);
        clampLength(spin, STICK_SPIN_CEILING);
        if (s.inertia == null) {
            torque.set(spin).mul(Math.max(1.0, s.mass));
        } else {
            s.inertia.transform(spin, torque);
        }
        // the demand rows are filled in from this torque by drive(), which is also where the turning
        // is given its extra weight, so there is one place that decides how the solve is asked
        askedTorque.set(torque);
    }

    /**
     * Works out what gravity is here, from what the body did against what it was asked to do.
     *
     * <p>Nobody has to configure it and it is right in a dimension that does not obey the usual
     * nine point eight: whatever acceleration is left over once the thrusters have accounted for
     * theirs is gravity. Only called once a tick, and only while the core is in charge, because a
     * hull being flown by hand is not evidence of anything.
     */
    public void measureGravity(double measuredVerticalAcceleration, double askedForVerticalAcceleration) {
        double estimate = askedForVerticalAcceleration - measuredVerticalAcceleration;
        if (!Double.isFinite(estimate)) {
            return;
        }
        estimate = Math.max(0.0, Math.min(40.0, estimate));
        state.gravity += (estimate - state.gravity) * GRAVITY_TRACKING;
    }

    // ------------------------------------------------------------------ the solve

    /** The sum of the squares of every column: the safe size of a solve step, as described above. */
    private double trace() {
        double total = 0.0;
        for (double c : contributions) {
            total += c * c;
        }
        return total;
    }

    /**
     * The spin, as fast as anything is believed to be turning, in the body's frame.
     *
     * <p>Every damping term in this law multiplies the spin, so a spin that is wrong by a factor of a
     * thousand is a torque that is wrong by a thousand - and a hull coming apart, or one that has
     * just been reloaded, can report exactly that. Clamped here, at the read, because that is where
     * the number comes from; the readouts go on showing what the body really said.
     */
    private Vector3d believableRate() {
        rateRead.set(state.rate);
        clampLength(rateRead, RATE_CLAMP);
        return rateRead;
    }

    private static void normalize(double[] vector) {
        double norm = 0.0;
        for (double v : vector) {
            norm += v * v;
        }
        norm = Math.sqrt(norm);
        if (norm > 1.0e-12) {
            for (int i = 0; i < vector.length; i++) {
                vector[i] /= norm;
            }
        }
    }

    /**
     * Points every throat at what the hull needs, as far as its hinge will go.
     *
     * <p>This is what makes a swinging nozzle worth having: instead of pushing wherever it happens to
     * be bolted and leaving the rest to luck, each one leans its thrust towards the direction the
     * hull wants to be pushed. A bank of them all leaning the same way is a bank that pulls together,
     * and a ship with four good thrusters and a hand on the sticks wants nothing else.
     *
     * <p>Nought is asked for, and nought comes of it, while the demand is nothing - so a hull at rest
     * sits with its throats centred rather than hunting.
     */
    private void aimNozzles(double timeStep) {
        // What is aimed at is what is being asked for, nudged towards what the last solve could not
        // deliver. The demand alone leaves the solve unable to argue with the aiming; the residual alone
        // throws the aiming away whenever the bank cannot answer something, which for a hull with its
        // thrusters all on one side is most of the time.
        scratch.set(demand[0], demand[1], demand[2]).fma(AIM_FOR_RESIDUAL, forceLeft);
        twist.set(demand[3], demand[4], demand[5]).fma(AIM_FOR_RESIDUAL, torqueLeft);
        if (scratch.lengthSquared() < 1.0e-12 && twist.lengthSquared() < 1.0e-12) {
            // nothing has been solved yet: aim at what is about to be asked for
            scratch.set(demand[0], demand[1], demand[2]);
            twist.set(demand[3], demand[4], demand[5]);
        }
        boolean shoving = scratch.lengthSquared() > 1.0e-12;
        if (shoving) {
            scratch.normalize();
        }
        /*
         * What each throat should be leaning towards, when it is not simply the direction the hull
         * wants to be pushed in. A nozzle turns its hull best about the axis square to both the turn
         * being asked for and its own arm: that is the direction in which its push does the most
         * turning, and it is the same arithmetic the solve uses, read backwards.
         */
        boolean turning = twist.lengthSquared() > 1.0e-12;
        double leaning = turning ? AIM_FOR_TORQUE * Math.min(1.0, unmetTorque) : 0.0;
        if (turning) {
            twist.normalize();
        }
        if (!shoving && leaning <= 0.0) {
            for (Nozzle nozzle : nozzles) {
                aim(nozzle, null, timeStep);
            }
            return;
        }
        for (Nozzle nozzle : nozzles) {
            if (leaning <= 0.0) {
                aim(nozzle, shoving ? scratch : null, timeStep);
                continue;
            }
            // the way this nozzle's own arm turns the hull best, mixed in with the shove it is needed for
            drift.set(twist).cross(nozzle.arm);
            if (drift.lengthSquared() < 1.0e-9) {
                // its arm lies along the turn being asked for, so leaning does nothing for it
                aim(nozzle, shoving ? scratch : null, timeStep);
                continue;
            }
            drift.normalize().mul(leaning);
            if (shoving) {
                drift.add(scratch);
            }
            aim(nozzle, drift.normalize(), timeStep);
        }
    }

    /**
     * Aims one throat, and swings it there at a bounded rate.
     *
     * <p>The rate is not a detail: a hinge that answers instantly passes through the whole cone in
     * one step whenever the demand flickers, and on a hull being shoved about by the weather it
     * flickers every step. Bounded, it sweeps, which is what the thing on the bench does too.
     *
     * <p>Both angles are measured about the direction the nozzle pushes, because that is the frame
     * the law thinks in. The throat on the model points the other way, so the renderer turns it the
     * other way about the vertical - the tilt is the same either way round, the turn is not.
     */
    private void aim(Nozzle nozzle, Vector3d wanted, double timeStep) {
        if (!nozzle.attached || nozzle.mount.lengthSquared() < 1.0e-9) {
            /*
             * Nothing to aim. A nozzle whose thruster has gone has no mount left - and turning a
             * vector about no axis at all is how noughts and crosses get into a force, which the
             * engine then writes into the body and does not forget. It pushes nowhere instead.
             */
            nozzle.yaw = 0.0;
            nozzle.pitch = 0.0;
            nozzle.direction.set(0.0, 0.0, 0.0);
            return;
        }
        double yaw = 0.0;
        double pitch = 0.0;
        if (wanted != null && nozzle.gimbal > 1.0e-6) {
            double polar = Math.acos(Math.max(-1.0, Math.min(1.0, nozzle.mount.dot(wanted))));
            pitch = Math.min(polar, nozzle.gimbal);
            // the tilt first, since it is the hinge inside the other one
            swing(usableHinge(nozzle), pitch, nozzle.mount, tilted);
            /*
             * And then how far round the mount to spin to face the demand.
             *
             * The spin is measured in the plane the mount is square to, so the part of both
             * directions that lies along the mount has to come out of the dot product before the
             * angle is taken. Without that the spin comes out short: a throat asked to lean
             * twenty-two and a half degrees towards a demand lands at twenty-nine, so it leans
             * further than its hinge and pushes the hull somewhere nobody asked for - and the
             * efficiency it is charged for in the solve is not the one it delivers.
             *
             * The spin is free, because a turret turns all the way round; it is the tilt that the
             * hinge limits, so only the tilt is held to the gimbal.
             */
            nozzle.tangent.set(tilted).cross(wanted);
            double acrossTheMount = nozzle.mount.dot(nozzle.tangent);
            double alongTheMount = tilted.dot(wanted)
                    - nozzle.mount.dot(tilted) * nozzle.mount.dot(wanted);
            yaw = Math.atan2(acrossTheMount, alongTheMount);
        }
        double most = Math.max(0.0, nozzle.slew) * Math.max(1.0e-3, timeStep);
        // and whichever way round is the short way, since a throat asked for something behind it has
        // two ways to turn and only one of them is the one it would take
        double toTurn = Math.atan2(Math.sin(yaw - nozzle.yaw), Math.cos(yaw - nozzle.yaw));
        nozzle.yaw += Math.max(-most, Math.min(most, toTurn));
        nozzle.pitch += Math.max(-most, Math.min(most, pitch - nozzle.pitch));
        aimOf(nozzle.mount, nozzle.pitchHinge, nozzle.yaw, nozzle.pitch, nozzle.direction);
    }

    /**
     * The direction a nozzle pushes with its throat swung to the two angles.
     *
     * <p>Shared with the thruster itself, which has to push along exactly the direction the law
     * allotted its throttle for: two copies of this arithmetic that disagreed by a sign would make a
     * hull whose thrust goes one way while its engine is visibly pointing another.
     */
    public static Vector3d aimOf(Vector3d mount, Vector3d hinge, double yaw, double pitch, Vector3d dest) {
        org.joml.Quaterniond turn = new org.joml.Quaterniond();
        Vector3d landed = new Vector3d();
        turn.fromAxisAngleRad(hinge, pitch).transform(mount, landed);
        turn.fromAxisAngleRad(mount, yaw).transform(landed, dest);
        return dest;
    }

    /**
     * How much of its rated thrust a nozzle still makes with its throat off its mount.
     *
     * <p>Falls off with the cosine: all of it while the throat is where it was bolted, and half of it
     * at the far end of its swing. Not the square of the cosine, which is the tidier story and the
     * one the pack's other ship systems tell - under that, a throat swung ninety degrees makes
     * exactly nothing, which makes a wide hinge worth no more than the narrow one it replaced: a hull
     * with its thrusters on the walls could point them at the sky and still not lift itself, and the
     * hinge would have been a decoration. Half is a throat that is straining, which is what a throat
     * swung that far is.
     *
     * <p>Both sides of the ship's arithmetic call this: the allocator, so its plan is honest, and the
     * thruster, so what it delivers matches the plan. One definition, so they cannot drift apart.
     */
    public static double efficiency(Vector3d mount, Vector3d direction) {
        double aligned = Math.max(-1.0, Math.min(1.0, mount.dot(direction)));
        return EFFICIENCY_AT_THE_HINGE + (1.0 - EFFICIENCY_AT_THE_HINGE) * aligned;
    }

    /** Turns a vector about an axis by the given angle. The axis must be a unit vector. */
    private void swing(Vector3d axis, double radians, Vector3d from, Vector3d dest) {
        turn.fromAxisAngleRad(axis, radians).transform(from, dest);
    }

    /**
     * How far a hull is from the attitude it is holding: the axis and the angle of the turn between
     * the two, in the hull's own frame.
     *
     * <p>Read out of the two orientations the way the pack's other flight controller does it, and for
     * the same reason: an axis and an angle has one right size at every angle, where a bare cross
     * product falls to nothing at the one attitude a tumbled hull is most likely to be in.
     */
    public static Vector3d attitudeError(org.joml.Quaterniondc current, org.joml.Quaterniondc target,
                                         Vector3d dest) {
        org.joml.Quaterniond error = new org.joml.Quaterniond(current).invert().mul(target);
        if (error.w < 0.0) {
            // a rotation and its negation are the same rotation; take the shorter way round
            error.set(-error.x, -error.y, -error.z, -error.w);
        }
        double w = Math.max(-1.0, Math.min(1.0, error.w));
        double angle = 2.0 * Math.acos(w);
        double sine = Math.sqrt(Math.max(0.0, 1.0 - w * w));
        if (sine < 1.0e-6 || angle < 1.0e-9) {
            return dest.set(0.0, 0.0, 0.0);
        }
        return dest.set(error.x / sine, error.y / sine, error.z / sine).mul(angle);
    }

    /**
     * The axis a throat's tilt turns about: the one it was built with, unless that lies along the
     * mount, in which case no tilt is possible at all and any axis square to the mount will do.
     *
     * <p>A hinge in the wrong plane is not something a thruster can be built with, but it is
     * something a saved ship can be carrying, and the failure mode is silent: the throat is asked to
     * lean, the hinge turns it about its own axis, and the direction comes back unchanged - so the
     * hull reports thrusters that will not point anywhere, which looks like a law that has stopped
     * working rather than a hinge that was never in the right place.
     */
    private Vector3d usableHinge(Nozzle nozzle) {
        if (Math.abs(nozzle.pitchHinge.dot(nozzle.mount)) < 0.99) {
            return nozzle.pitchHinge;
        }
        if (Math.abs(nozzle.mount.x) < 0.9) {
            hingeWork.set(1.0, 0.0, 0.0);
        } else if (Math.abs(nozzle.mount.y) < 0.9) {
            hingeWork.set(0.0, 1.0, 0.0);
        } else {
            hingeWork.set(0.0, 0.0, 1.0);
        }
        return hingeWork.cross(nozzle.mount).normalize();
    }

    private static double clamp(double value) {
        return value < 0.0 ? 0.0 : Math.min(value, 1.0);
    }

    private static double clamp(double value, double least, double most) {
        return value < least ? least : Math.min(value, most);
    }

    private static void clampLength(Vector3d vector, double limit) {
        double length = vector.length();
        if (length > limit && length > 1.0e-9) {
            vector.mul(limit / length);
        }
    }

    /**
     * What the bank is really pushing with, summed over every nozzle, in the hull's frame.
     *
     * <p>Read from the same numbers the solve used, so that the force the core hands the physics
     * engine is the force the solve planned - not a second opinion worked out from the geometry a
     * moment later, which is how a ship ends up with a turning moment nobody asked for.
     */
    public Vector3d achievedForce(Vector3d dest) {
        return dest.set(achieved[0], achieved[1], achieved[2]);
    }

    /** The turning the bank is really making, summed over every nozzle, in the hull's frame. */
    public Vector3d achievedTorque(Vector3d dest) {
        double span = Math.max(1.0, state.span);
        return dest.set(achieved[3], achieved[4], achieved[5]).mul(span);
    }

    /** True when every number in the array is a number at all. */
    private static boolean isFinite(double[] values) {
        for (double value : values) {
            if (!Double.isFinite(value)) {
                return false;
            }
        }
        return true;
    }
}
