package com.deepspacedeployer.impact;

import com.simibubi.create.content.kinetics.base.IRotate;

/**
 * The three motor grades. Higher grades turn faster, take more stress, cut faster
 * and drink more fluid; they also need a higher shaft speed before they bite.
 */
public enum MotorTier {

    /** 低：安山机壳级别 */
    ANDESITE("andesite", 64.0f, 8.0f, 12.0f, IRotate.SpeedLevel.SLOW),
    /** 中：黄铜机壳级别 */
    BRASS("brass", 128.0f, 12.0f, 20.0f, IRotate.SpeedLevel.MEDIUM),
    /** 高：工业级别 —— 额定 256 RPM，正好 4096 SU */
    INDUSTRIAL("industrial", 256.0f, 16.0f, 32.0f, IRotate.SpeedLevel.FAST);

    /** Fluid burnt while cutting, in mB per second. Nothing is drawn when idle. */
    public static final float FLUID_PER_SECOND = 4.0f;

    private final String id;
    private final float ratedSpeed;
    private final float stressImpactPerRpm;
    private final float breakPower;
    private final IRotate.SpeedLevel speedLevel;

    MotorTier(String id, float ratedSpeed, float stressImpactPerRpm, float breakPower,
              IRotate.SpeedLevel speedLevel) {
        this.id = id;
        this.ratedSpeed = ratedSpeed;
        this.stressImpactPerRpm = stressImpactPerRpm;
        this.breakPower = breakPower;
        this.speedLevel = speedLevel;
    }

    public String id() {
        return id;
    }

    /** Shaft speed at which the motor reaches full impact power. */
    public float ratedSpeed() {
        return ratedSpeed;
    }

    /** Create scales stress by speed, so impact x ratedSpeed is the stress bill at full tilt. */
    public float stressImpactPerRpm() {
        return stressImpactPerRpm;
    }

    /** Total stress drawn while running at the rated speed. */
    public float stressAtRatedSpeed() {
        return stressImpactPerRpm * ratedSpeed;
    }

    /** Progress gained per tick against a hardness 1 block, at the rated speed. */
    public float breakPower() {
        return breakPower;
    }

    public IRotate.SpeedLevel speedLevel() {
        return speedLevel;
    }

    /** Below this the motor stalls and stops cutting. */
    public float minimumSpeed() {
        return ratedSpeed * 0.25f;
    }
}
