package com.deepspacedeployer.nuclear.compat;

import com.deepspacedeployer.nuclear.NuclearStorageModule;
import com.deepspacedeployer.nuclear.block.FuelRodStorageBlockEntity;
import mekanism.api.heat.HeatAPI;
import mekanism.api.heat.IHeatHandler;
import mekanism.common.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.minecraft.core.Direction;

/** Loaded only when Mekanism is present. A thermostatically maintained heat source. */
public final class MekHeatBridge implements IHeatHandler {
    private final FuelRodStorageBlockEntity owner;
    private MekHeatBridge(FuelRodStorageBlockEntity owner) { this.owner = owner; }
    public static void register(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.HEAT, NuclearStorageModule.STORAGE_ENTITY.get(), (be, side) -> {
            if (!(be.heatBridge instanceof MekHeatBridge)) be.heatBridge = new MekHeatBridge(be);
            return (MekHeatBridge) be.heatBridge;
        });
    }
    public static void transferToNeighbors(FuelRodStorageBlockEntity owner) {
        var level = owner.getLevel();
        if (level == null || level.isClientSide || owner.generated <= 0) return;
        double sourceTemperature = NuclearStorageModule.HEAT_TEMPERATURE.get();
        for (Direction side : Direction.values()) {
            var pos = owner.getBlockPos().relative(side);
            if (!level.hasChunkAt(pos)) continue;
            IHeatHandler target = level.getCapability(Capabilities.HEAT, pos, side.getOpposite());
            if (target == null || target instanceof MekHeatBridge) continue;
            double temperature = target.getTotalTemperature();
            double capacity = target.getTotalHeatCapacity();
            double resistance = 1 + target.getTotalInverseConduction();
            if (!Double.isFinite(temperature) || !Double.isFinite(capacity) || !Double.isFinite(resistance)
                || capacity <= 0 || resistance <= 0 || temperature >= sourceTemperature) continue;
            // Mekanism sources actively send heat; a capability alone is not a heat pump.
            // Bound by target capacity so a small neighbor never overshoots our thermostat.
            double transfer = (sourceTemperature - temperature) * Math.min(1.0E9, capacity) / Math.max(2, resistance);
            if (Double.isFinite(transfer) && transfer > 0) target.handleHeat(transfer);
        }
    }
    @Override public int getHeatCapacitorCount() { return 1; }
    @Override public double getTemperature(int capacitor) {
        if (capacitor != 0) return HeatAPI.AMBIENT_TEMP;
        return owner.generated > 0 ? NuclearStorageModule.HEAT_TEMPERATURE.get()
            : owner.getLevel() == null ? HeatAPI.AMBIENT_TEMP : HeatAPI.getAmbientTemp(owner.getLevel(), owner.getBlockPos());
    }
    @Override public double getInverseConduction(int capacitor) { return 1; }
    @Override public double getHeatCapacity(int capacitor) { return capacitor == 0 ? 1.0E9 : 0; }
    @Override public void handleHeat(int capacitor, double transfer) {
        // Deliberately no stored thermal state: heat is replenished only while generating.
        // External NaN/Infinity and large transfers cannot corrupt the temperature.
    }
}
