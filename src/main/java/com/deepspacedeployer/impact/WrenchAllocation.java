package com.deepspacedeployer.impact;

/**
 * Hands each thruster the force it is to make, so that the bank together makes the wrench asked for.
 *
 * <p>This is the pack's other flight controller's allocator, ported: it solves for one force vector per
 * thruster - three numbers each, in the hull's own frame - so that the sum of them is the force asked
 * for and the sum of their moments about the centre of mass is the torque asked for. Both are wanted at
 * once and neither is more important than the other, which is why this is one problem and not two.
 *
 * <p>What it does that the hand-written solve this replaced did not:
 *
 * <ul>
 *   <li><b>The cone is exact.</b> A nozzle can only push inside the angle its throat can swing to, and
 *       the projection here puts a force that falls outside that cone back onto its edge - by geometry,
 *       once, at every step, rather than by leaning an aim and hoping the solve agrees. A bank whose
 *       nozzles are all pointed one way is then *told* what it cannot do instead of being asked for it.
 *   <li><b>The units are real.</b> Newtons and newton-metres go in together. The law this replaced put
 *       torque into "a push at the rim" by dividing by the hull's size so the two could be added up, and
 *       that length then had to be right on both sides of the solve or the ship rolled four times too
 *       hard.
 *   <li><b>Wrench first, then effort.</b> Two solves are run - one that only cares about making the
 *       wrench, one that also prefers small throttles - and the cheap one is used only if it does not
 *       give up any wrench to get cheap. A tie-break, decided rather than weighted.
 * </ul>
 *
 * <p>The method is ADMM: the problem is split into "what the wrench wants" (a least-squares step, which
 * is a linear solve) and "what the nozzles can do" (the projection above), and the two are pushed
 * towards each other until they meet. The linear solve is factored once and reused for every step,
 * because only its right-hand side changes.
 *
 * <p>Nothing here knows about Minecraft: it is arrays of doubles in and arrays of doubles out, which is
 * what makes it the one part of the flight control that can be checked offline, number for number.
 */
public final class WrenchAllocation {

    /** Weight of the preference for small throttles, when the cheap solve is being tried. */
    private static final double DEFAULT_LAMBDA = 0.01;
    /** ADMM step size. One is the pack's controller's own value and there is nothing to tune here. */
    private static final double RHO = 1.0;
    /** The most steps the split is given before the answer so far is used. */
    private static final int MAX_ITERATIONS = 120;
    /** When the two halves count as having met. Absolute, plus a relative part, as the pack has them. */
    private static final double ABSOLUTE_TOLERANCE = 1.0e-7;
    private static final double RELATIVE_TOLERANCE = 1.0e-8;

    private WrenchAllocation() {
    }

    /**
     * What each thruster was told to make, and what that adds up to.
     *
     * @param forces one force vector per thruster, in the hull's own frame, in newtons
     * @param actualForce the sum of them
     * @param actualTorque the sum of their moments about the centre of mass
     */
    public record Result(double[][] forces, double[] actualForce, double[] actualTorque) {
    }

    /**
     * The force each thruster should make, wrench first and effort second.
     *
     * @param arms where each thruster pushes from, relative to the centre of mass, in the hull's frame
     * @param directions the way each thruster pushes when its throat is centred, in the same frame
     * @param maxThrust the most each can make, in newtons
     * @param halfAngleDeg how far each throat can swing off its mount, in degrees
     * @param targetForce the force the bank is to make together, in the hull's frame, in newtons
     * @param targetTorque the torque it is to make together, in newton-metres
     * @param count how many of the entries are real
     */
    public static Result solve(double[][] arms, double[][] directions, double[] maxThrust,
                               double[] halfAngleDeg, double[] targetForce, double[] targetTorque,
                               int count) {
        Result best = solveOnce(arms, directions, maxThrust, halfAngleDeg, targetForce, targetTorque,
                count, 0.0, 0.0);
        // and then the cheap answer, if it costs nothing to take it
        Result cheap = solveOnce(arms, directions, maxThrust, halfAngleDeg, targetForce, targetTorque,
                count, DEFAULT_LAMBDA, 0.0);
        double bestMiss = wrenchResidualSquared(best, targetForce, targetTorque);
        double cheapMiss = wrenchResidualSquared(cheap, targetForce, targetTorque);
        double tolerance = 1.0e-12 * Math.max(1.0, bestMiss);
        if (!Double.isFinite(cheapMiss) || cheapMiss > bestMiss + tolerance) {
            return best;
        }
        double bestEffort = effortSquared(best);
        double cheapEffort = effortSquared(cheap);
        double effortTolerance = 1.0e-12 * Math.max(1.0, bestEffort);
        return Double.isFinite(cheapEffort) && cheapEffort + effortTolerance < bestEffort ? cheap : best;
    }

    /** One ADMM solve, with the given preference for small throttles. */
    private static Result solveOnce(double[][] arms, double[][] directions, double[] maxThrust,
                                    double[] halfAngleDeg, double[] targetForce, double[] targetTorque,
                                    int count, double lambda, double sparsity) {
        if (count <= 0) {
            return new Result(new double[0][3], new double[]{0.0, 0.0, 0.0}, new double[]{0.0, 0.0, 0.0});
        }
        int variables = 3 * count;
        double[][] a = buildWrenchMap(arms, count);
        double[] wanted = {
                targetForce[0], targetForce[1], targetForce[2],
                targetTorque[0], targetTorque[1], targetTorque[2]};
        // the normal equations: (A'A + (lambda + 1)I), factored once
        double[][] q = new double[variables][variables];
        double[] atw = new double[variables];
        for (int i = 0; i < variables; i++) {
            for (int j = 0; j < variables; j++) {
                double sum = 0.0;
                for (int k = 0; k < 6; k++) {
                    sum += a[k][i] * a[k][j];
                }
                q[i][j] = sum;
            }
            q[i][i] += lambda + RHO;
            double sum = 0.0;
            for (int k = 0; k < 6; k++) {
                sum += a[k][i] * wanted[k];
            }
            atw[i] = sum;
        }
        int[] pivots = luFactor(q);
        double[] z = new double[variables];
        double[] dual = new double[variables];
        double[] previousZ = new double[variables];
        for (int iteration = 0; iteration < MAX_ITERATIONS; iteration++) {
            System.arraycopy(z, 0, previousZ, 0, variables);
            double[] rhs = new double[variables];
            for (int i = 0; i < variables; i++) {
                rhs[i] = atw[i] + RHO * (z[i] - dual[i]);
            }
            double[] u = luSolve(q, pivots, rhs);
            for (int i = 0; i < variables; i++) {
                z[i] = u[i] + dual[i];
            }
            projectToFeasible(z, directions, maxThrust, halfAngleDeg, count, sparsity);
            double primalSquared = 0.0;
            double dualSquared = 0.0;
            double zSquared = 0.0;
            for (int i = 0; i < variables; i++) {
                dual[i] += u[i] - z[i];
                double primal = u[i] - z[i];
                double change = RHO * (z[i] - previousZ[i]);
                primalSquared += primal * primal;
                dualSquared += change * change;
                zSquared += z[i] * z[i];
            }
            double primalResidual = Math.sqrt(primalSquared);
            double dualResidual = Math.sqrt(dualSquared);
            double absolute = Math.sqrt(variables) * ABSOLUTE_TOLERANCE;
            if (Double.isFinite(primalResidual) && Double.isFinite(dualResidual)
                    && primalResidual <= absolute + RELATIVE_TOLERANCE * Math.sqrt(zSquared)
                    && dualResidual <= absolute) {
                break;
            }
        }
        double[][] forces = new double[count][3];
        double[] actualForce = new double[3];
        double[] actualTorque = new double[3];
        for (int i = 0; i < count; i++) {
            double fx = z[3 * i];
            double fy = z[3 * i + 1];
            double fz = z[3 * i + 2];
            forces[i][0] = fx;
            forces[i][1] = fy;
            forces[i][2] = fz;
            actualForce[0] += fx;
            actualForce[1] += fy;
            actualForce[2] += fz;
            double rx = arms[i][0];
            double ry = arms[i][1];
            double rz = arms[i][2];
            actualTorque[0] += ry * fz - rz * fy;
            actualTorque[1] += rz * fx - rx * fz;
            actualTorque[2] += rx * fy - ry * fx;
        }
        return new Result(forces, actualForce, actualTorque);
    }

    /**
     * The six rows that turn three force components per thruster into the wrench they make.
     *
     * <p>Three rows are the forces added up; three are the moments, which are the arm crossed with the
     * force - the same cross product the physics engine works out for a push that lands off centre.
     */
    private static double[][] buildWrenchMap(double[][] arms, int count) {
        double[][] a = new double[6][3 * count];
        for (int i = 0; i < count; i++) {
            a[0][3 * i] = 1.0;
            a[1][3 * i + 1] = 1.0;
            a[2][3 * i + 2] = 1.0;
            double rx = arms[i][0];
            double ry = arms[i][1];
            double rz = arms[i][2];
            a[3][3 * i] = 0.0;
            a[3][3 * i + 1] = -rz;
            a[3][3 * i + 2] = ry;
            a[4][3 * i] = rz;
            a[4][3 * i + 1] = 0.0;
            a[4][3 * i + 2] = -rx;
            a[5][3 * i] = -ry;
            a[5][3 * i + 1] = rx;
            a[5][3 * i + 2] = 0.0;
        }
        return a;
    }

    /**
     * Puts every thruster's force back inside what that thruster can actually do.
     *
     * <p>Three clamps, applied in order, and the order matters: first the cone - a force outside the
     * angle the throat can reach is rotated back onto the edge of the cone, keeping as much of its size
     * as the geometry allows - then the preference for shutting a thruster off altogether, then the
     * rating. What comes out is what the nozzle will really push with.
     */
    private static void projectToFeasible(double[] u, double[][] directions, double[] maxThrust,
                                          double[] halfAngleDeg, int count, double sparsity) {
        for (int i = 0; i < count; i++) {
            double fx = u[3 * i];
            double fy = u[3 * i + 1];
            double fz = u[3 * i + 2];
            double nx = directions[i][0];
            double ny = directions[i][1];
            double nz = directions[i][2];
            double cos = Math.cos(Math.toRadians(halfAngleDeg[i]));
            double sin = Math.sin(Math.toRadians(halfAngleDeg[i]));
            double magnitude = Math.sqrt(fx * fx + fy * fy + fz * fz);
            double along;
            if (magnitude > 1.0e-12 && (along = fx * nx + fy * ny + fz * nz) < cos * magnitude) {
                double perpX = fx - along * nx;
                double perpY = fy - along * ny;
                double perpZ = fz - along * nz;
                double perp = Math.sqrt(perpX * perpX + perpY * perpY + perpZ * perpZ);
                if (along <= -sin * magnitude) {
                    // further behind the nozzle than the cone can reach even at its edge: it is off
                    fx = 0.0;
                    fy = 0.0;
                    fz = 0.0;
                } else if (perp > 1.0e-9 * magnitude) {
                    // rotate it back until it lies on the cone: the same direction along the mount and
                    // across it, but at the angle the throat can actually reach
                    double projected = along * cos + perp * sin;
                    double share = projected / perp;
                    fx = projected * cos * nx + sin * share * perpX;
                    fy = projected * cos * ny + sin * share * perpY;
                    fz = projected * cos * nz + sin * share * perpZ;
                } else if (along < 0.0) {
                    fx = 0.0;
                    fy = 0.0;
                    fz = 0.0;
                }
            }
            double size = Math.sqrt(fx * fx + fy * fy + fz * fz);
            if (sparsity > 0.0 && size > 1.0e-12) {
                double shrunk = Math.max(0.0, size - sparsity * maxThrust[i]);
                if (shrunk < 1.0e-12) {
                    fx = 0.0;
                    fy = 0.0;
                    fz = 0.0;
                    size = 0.0;
                } else {
                    double scale = shrunk / size;
                    fx *= scale;
                    fy *= scale;
                    fz *= scale;
                    size = shrunk;
                }
            }
            if (size > maxThrust[i] && size > 1.0e-12) {
                double scale = maxThrust[i] / size;
                fx *= scale;
                fy *= scale;
                fz *= scale;
            }
            u[3 * i] = fx;
            u[3 * i + 1] = fy;
            u[3 * i + 2] = fz;
        }
    }

    /** How far off the wrench the answer is, force and torque together, in their own units. */
    private static double wrenchResidualSquared(Result result, double[] targetForce, double[] targetTorque) {
        double sum = 0.0;
        for (int axis = 0; axis < 3; axis++) {
            double forceError = targetForce[axis] - result.actualForce()[axis];
            double torqueError = targetTorque[axis] - result.actualTorque()[axis];
            sum += forceError * forceError + torqueError * torqueError;
        }
        return sum;
    }

    /** How much thrust the answer spends, added up over the bank. */
    private static double effortSquared(Result result) {
        double sum = 0.0;
        for (double[] force : result.forces()) {
            sum += force[0] * force[0] + force[1] * force[1] + force[2] * force[2];
        }
        return sum;
    }

    /** LU decomposition with partial pivoting, in place, returning the row swaps. */
    private static int[] luFactor(double[][] a) {
        int n = a.length;
        int[] pivots = new int[n];
        for (int j = 0; j < n; j++) {
            int p = j;
            for (int i = j + 1; i < n; i++) {
                if (Math.abs(a[i][j]) > Math.abs(a[p][j])) {
                    p = i;
                }
            }
            pivots[j] = p;
            double[] row = a[j];
            a[j] = a[p];
            a[p] = row;
            if (Math.abs(a[j][j]) < 1.0e-14) {
                continue;
            }
            for (int i = j + 1; i < n; i++) {
                a[i][j] /= a[j][j];
                for (int k = j + 1; k < n; k++) {
                    a[i][k] -= a[i][j] * a[j][k];
                }
            }
        }
        return pivots;
    }

    /** Solves from a factorisation made by {@link #luFactor}. */
    private static double[] luSolve(double[][] lu, int[] pivots, double[] b) {
        int n = b.length;
        double[] x = b.clone();
        for (int i = 0; i < n; i++) {
            double t = x[i];
            x[i] = x[pivots[i]];
            x[pivots[i]] = t;
        }
        for (int i = 1; i < n; i++) {
            for (int j = 0; j < i; j++) {
                x[i] -= lu[i][j] * x[j];
            }
        }
        for (int i = n - 1; i >= 0; i--) {
            for (int j = i + 1; j < n; j++) {
                x[i] -= lu[i][j] * x[j];
            }
            if (Math.abs(lu[i][i]) > 1.0e-14) {
                x[i] /= lu[i][i];
            }
        }
        return x;
    }
}
