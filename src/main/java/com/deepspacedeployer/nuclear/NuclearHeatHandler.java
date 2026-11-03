package com.deepspacedeployer.nuclear;

import mekanism.api.heat.IHeatHandler;

import java.util.function.DoubleSupplier;

/**
 * 核燃料棒存储仓的热量接口（Mekanism）。
 *
 * <p>按文档 §4.5：Mekanism 的热量是<b>按相邻面</b>传递的，所以六面都注册这个能力即可，
 * 不需要"范围供热"。温度只在发电时是熔岩级（{@link NuclearFuelStorageBlockEntity#HEAT_KELVIN}），
 * 不发电时回落到环境温度。热容很大、热阻很小，保证它是个"稳定的热源"而不是被抽凉的水袋。</p>
 */
public class NuclearHeatHandler implements IHeatHandler {

    private final DoubleSupplier temperature;
    private final double ambient;

    public NuclearHeatHandler(DoubleSupplier temperature, double ambient) {
        this.temperature = temperature;
        this.ambient = ambient;
    }

    @Override
    public int getHeatCapacitorCount() {
        return 1;
    }

    @Override
    public double getTemperature(int capacitor) {
        return Math.max(this.ambient, this.temperature.getAsDouble());
    }

    /** 热阻：越小越容易导热（0.01 ≈ 很好的导体） */
    @Override
    public double getInverseConduction(int capacitor) {
        return 0.01D;
    }

    /** 热容：越大越"抗降温"（1000 相当于一坨金属） */
    @Override
    public double getHeatCapacity(int capacitor) {
        return 1000.0D;
    }

    /** 外部灌入/抽走热量：作为稳定热源，不改变自身温度 */
    @Override
    public void handleHeat(int capacitor, double transfer) {
        // 无限热源，忽略传热对自身的影响
    }
}
