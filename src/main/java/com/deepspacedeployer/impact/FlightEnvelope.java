package com.deepspacedeployer.impact;

/**
 * The two limiters that make a hand-flown hull feel steady, ported from the pack's other flight
 * controller.
 *
 * <p>Both are the same idea applied twice: a demand that is about to overshoot is not clamped to a
 * ceiling, it is clamped to what can still be <em>stopped</em> in the time and the distance left. That is
 * the difference between a controller that shoves a hull at its limit and then has to fight the
 * overshoot, and one that arrives and stays - and it is why the pack's controller feels steady without
 * any of its gains being remarkable.
 *
 * <p>The two places it is applied here:
 *
 * <ul>
 *   <li><b>Rate.</b> The rotation channel asks for an angular acceleration, and what a pilot's hand
 *       means by it is a speed to be turning at. The limiter looks one quarter of a second ahead: no
 *       demand is passed that could carry the rate past the commanded maximum before that horizon is
 *       out. Nothing then overshoots, so nothing has to be recovered from.
 *   <li><b>Bank.</b> A hull being brought level rolls towards level and must not sail past it. The
 *       limiter works out the fastest it may be rolling and still be able to stop inside the angle that
 *       is left, and holds the roll inside that - so the ship leans over to exactly the angle asked for
 *       and settles there, without the wobble that a plain spring at a hard limit produces.
 * </ul>
 *
 * <p>Nothing here knows about Minecraft or about hulls: it is arithmetic on doubles, which is what
 * makes it the part of the flight control that can be checked against cases whose answers are known.
 */
public final class FlightEnvelope {

    /** How far ahead the rate limiter looks, in seconds. A quarter of a second is the pack's own. */
    private static final double RATE_HORIZON = 0.25;
    /** How long a roll that has already overrun the rate it should have is given to come back. */
    private static final double SOFT_RECOVERY_SECONDS = 0.2;
    /** How much of a bank limit is held back as a guard, so the limit itself is never touched. */
    private static final double BANK_GUARD = Math.toRadians(0.25);
    /** The smallest and largest fraction of a bank limit that is treated as a recovery zone. */
    private static final double MIN_RECOVERY = Math.toRadians(0.5);
    private static final double MAX_RECOVERY = Math.toRadians(5.0);

    private FlightEnvelope() {
    }

    /**
     * The angular acceleration the pilot is allowed to have, given the rate they are turning at already.
     *
     * <p>What a stick asks for is "turn at this rate"; what the physics takes is an acceleration. Asking
     * for the acceleration that would reach that rate instantly is what makes a ship overshoot and
     * hunt: it arrives at the rate and the demand is still there. So the demand is limited to what keeps
     * the rate inside the commanded maximum for the whole of the horizon, which is a one-line
     * inequality: the acceleration may not be more than the distance to the limit divided by the time
     * left. Near the limit the allowed acceleration fades to nought rather than reversing, and the
     * pilot feels the ship settle onto the rate instead of fighting for it.
     *
     * @param requested the angular acceleration wanted, in radians per second squared
     * @param rate the rate the hull is turning at now, in radians per second
     * @param most the fastest it is to be turning, in radians per second
     * @param timeStep how long the step being asked about is, in seconds
     */
    public static double limitRate(double requested, double rate, double most, double timeStep) {
        if (!Double.isFinite(requested) || !Double.isFinite(rate) || !Double.isFinite(most)) {
            return 0.0;
        }
        double horizon = Math.max(RATE_HORIZON, Double.isFinite(timeStep) && timeStep > 0.0
                ? timeStep : RATE_HORIZON);
        double limit = Math.max(0.0, most);
        return clamp(requested, (-limit - rate) / horizon, (limit - rate) / horizon);
    }

    /**
     * The roll acceleration a hull may have while it is being brought level.
     *
     * <p>The angle that is left, the rate it is rolling at, and what the thrusters can manage together
     * say how fast it is allowed to be rolling now: anything more and the ship cannot stop before it has
     * gone past level, and a ship that goes past level and comes back is a ship that wobbles. Inside the
     * limit it is left to the levelling loop; outside it - which happens when a hull is shoved past its
     * own bank limit - an acceleration that brings it back is insisted on, graduated by how far out it
     * is so that the recovery does not itself become the shove.
     *
     * @param requested the roll acceleration wanted, in radians per second squared
     * @param bank how far the hull is rolled from level now, in radians
     * @param rollRate the rate it is rolling at, in radians per second
     * @param maxBank how far it is allowed to be rolled, in radians
     * @param maxAccel the most roll acceleration available, in radians per second squared
     * @param maxRate the fastest it is allowed to roll, in radians per second
     * @param timeStep how long the step being asked about is, in seconds
     */
    public static double limitBank(double requested, double bank, double rollRate, double maxBank,
                                   double maxAccel, double maxRate, double timeStep) {
        if (!Double.isFinite(requested) || !Double.isFinite(bank) || !Double.isFinite(rollRate)
                || !Double.isFinite(maxBank) || !Double.isFinite(maxAccel)
                || !Double.isFinite(maxRate) || !(timeStep > 1.0e-6)) {
            return requested;
        }
        double accelLimit = Math.abs(maxAccel);
        if (accelLimit <= 1.0e-9) {
            return 0.0;
        }
        double configured = Math.abs(maxBank);
        double guard = Math.min(BANK_GUARD, configured * 0.1);
        double limit = Math.max(0.0, configured - guard);
        double rateLimit = Math.max(0.0, Math.abs(maxRate));
        double wanted = clamp(requested, -accelLimit, accelLimit);
        // past the limit: the roll is coming back, and how firmly depends on how far past it is
        double recoveryZone = clamp(configured * 0.25, MIN_RECOVERY, MAX_RECOVERY);
        if (bank > limit + 1.0e-12) {
            double recovery = accelLimit * smoothStep(clamp((bank - limit) / recoveryZone, 0.0, 1.0));
            wanted = Math.min(wanted, -recovery);
        } else if (bank < -limit - 1.0e-12) {
            double recovery = accelLimit * smoothStep(clamp((-limit - bank) / recoveryZone, 0.0, 1.0));
            wanted = Math.max(wanted, recovery);
        }
        double highMargin = Math.max(0.0, limit - bank);
        double lowMargin = Math.max(0.0, limit + bank);
        double outwardHigh = Math.min(rateLimit, outwardLimit(highMargin, accelLimit, timeStep));
        double outwardLow = -Math.min(rateLimit, outwardLimit(lowMargin, accelLimit, timeStep));
        // and if it is already rolling outwards faster than that, it is brought back over a fifth of a
        // second rather than in one step, which is the difference between a correction and a jolt
        double lowTime = rollRate < outwardLow ? SOFT_RECOVERY_SECONDS : timeStep;
        double highTime = rollRate > outwardHigh ? SOFT_RECOVERY_SECONDS : timeStep;
        double lowAccel = Math.max(-accelLimit, (outwardLow - rollRate) / lowTime);
        double highAccel = Math.min(accelLimit, (outwardHigh - rollRate) / highTime);
        if (lowAccel <= highAccel) {
            return clamp(wanted, lowAccel, highAccel);
        }
        if (rollRate > outwardHigh) {
            return -accelLimit;
        }
        if (rollRate < outwardLow) {
            return accelLimit;
        }
        return wanted;
    }

    /**
     * The fastest a hull may be rolling outwards and still stop inside the angle that is left.
     *
     * <p>Exact, not a guess: rolling for one step at the most, and then braking at the most, covers
     * {@code a·dt} more than whatever speed it can be carrying, and the whole of it has to fit in the
     * margin. Solving that gives the speed, and the answer is the pack's own formula. A hull inside it
     * is free to roll; one outside it must be braking already.
     *
     * @param margin the angle left before the limit, in radians
     * @param accel the most roll acceleration available, in radians per second squared
     * @param timeStep how long the step is, in seconds
     */
    private static double outwardLimit(double margin, double accel, double timeStep) {
        if (margin <= 0.0) {
            return 0.0;
        }
        return Math.max(0.0, Math.sqrt(accel * accel * timeStep * timeStep + 2.0 * accel * margin)
                - accel * timeStep);
    }

    /** A smooth rise from nought to one, so a correction eases in rather than switching on. */
    private static double smoothStep(double value) {
        return value * value * (3.0 - 2.0 * value);
    }

    private static double clamp(double value, double least, double most) {
        return Math.max(least, Math.min(most, value));
    }
}
