package com.deepspacedeployer.nuclear.core;

/** Dependency-free accounting, shared by the block entity and regression checks. */
public final class GeneratorEngine {
    public static final long CAPACITY = 115_200_000_000L;
    public static final long ROD_ENERGY = 57_600_000_000L;
    public static final int ROD_LIFE = 576_000;
    public static final int RATE = 100_000;
    public static final int RUN_COST = 500;
    public static final int SLOT_COUNT = 6;
    public static final int MAX_RPM = 256;
    public static final int MAX_STRESS_CAPACITY = 2_000_000;
    // Create multiplies this base capacity by the source's RPM, once per source.
    public static final float STRESS_PER_RPM = (float) MAX_STRESS_CAPACITY / MAX_RPM;

    public static double stressCapacity(int rpm) {
        return (double) STRESS_PER_RPM * Math.clamp(rpm, 0, MAX_RPM);
    }

    public static final class Rod {
        public long energy;
        public int life;
        public Rod(long energy, int life) {
            this.energy = Math.clamp(energy, 0L, ROD_ENERGY);
            this.life = Math.clamp(life, 0, ROD_LIFE);
        }
        public boolean spent() { return energy <= 0 || life <= 0; }
    }
    public record Result(long stored, int generated, int activeRods, boolean running) {}

    public static Result tick(long stored, boolean enabled, int targetRpm, Rod[] rods) {
        stored = Math.clamp(stored, 0L, CAPACITY);
        boolean rotation = enabled && targetRpm > 0 && targetRpm <= MAX_RPM;
        long potential = 0;
        for (Rod rod : rods) if (rod != null && !rod.spent()) potential += Math.min(RATE, rod.energy);
        long room = CAPACITY - stored;
        // The first paid tick may use its own generation: a new, empty machine can start.
        boolean running = rotation && stored + Math.min(room, potential) >= RUN_COST;
        // Reserve the operating cost before charging, so the buffer can actually reach
        // its exact capacity. A buffer that started full still pauses all rods this tick.
        if (running) {
            stored -= RUN_COST;
            if (room > 0) room += RUN_COST;
        }
        int generated = 0;
        int active = 0;
        for (Rod rod : rods) {
            if (rod == null || rod.spent()) continue;
            long amount = running ? Math.min(room, Math.min(RATE, rod.energy)) : 0;
            if (amount > 0) {
                rod.energy -= amount;
                stored += amount;
                room -= amount;
                generated += (int) amount;
                active++;
            } else rod.life--;
        }
        return new Result(stored, generated, active, running);
    }
    private GeneratorEngine() {}
}
