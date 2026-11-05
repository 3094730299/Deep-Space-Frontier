package com.deepspacedeployer.nuclear.block;

import com.deepspacedeployer.nuclear.NuclearStorageModule;
import com.deepspacedeployer.nuclear.compat.MekHeatBridge;
import com.deepspacedeployer.nuclear.core.GeneratorEngine;
import com.deepspacedeployer.nuclear.item.FuelRodItem;
import com.deepspacedeployer.nuclear.menu.StorageMenu;
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.ItemStackHandler;

public final class FuelRodStorageBlockEntity extends GeneratingKineticBlockEntity implements MenuProvider {
    public long stored;
    public int generated;
    public int activeRods;
    public boolean enabled = true;
    public int targetRpm = 256;
    public boolean running;
    private float lastPublishedSpeed = Float.NaN;
    private int outputOffset;
    /** Lazy optional-integration storage. No Mekanism types leak into this class. */
    public Object heatBridge;
    public final ItemStackHandler inventory = new ItemStackHandler(GeneratorEngine.SLOT_COUNT) {
        @Override public int getSlotLimit(int slot) { return 1; }
        @Override public boolean isItemValid(int slot, ItemStack stack) { return stack.is(NuclearStorageModule.FUEL_ROD.get()); }
        @Override protected void onContentsChanged(int slot) { setChanged(); }
    };
    public final IEnergyStorage energyView = new IEnergyStorage() {
        @Override public int receiveEnergy(int amount, boolean simulate) { return 0; }
        @Override public int extractEnergy(int amount, boolean simulate) {
            int extracted = (int) Math.min(stored, Math.max(0, amount));
            if (!simulate && extracted > 0) { stored -= extracted; setChanged(); }
            return extracted;
        }
        @Override public int getEnergyStored() { return (int) Math.min(stored, Integer.MAX_VALUE); }
        @Override public int getMaxEnergyStored() { return Integer.MAX_VALUE; }
        @Override public boolean canExtract() { return true; }
        @Override public boolean canReceive() { return false; }
    };
    public FuelRodStorageBlockEntity(BlockPos pos, BlockState state) { super(NuclearStorageModule.STORAGE_ENTITY.get(), pos, state); }
    @Override public void setBlockState(BlockState state) {
        BlockState old = getBlockState();
        super.setBlockState(state);
        if (old.hasProperty(FuelRodStorageBlock.FACING) && state.hasProperty(FuelRodStorageBlock.FACING)
            && old.getValue(FuelRodStorageBlock.FACING) != state.getValue(FuelRodStorageBlock.FACING)) invalidateCapabilities();
    }
    @Override public void tick() {
        super.tick();
        if (level == null || level.isClientSide) return;
        pushEnergy();
        GeneratorEngine.Rod[] rods = new GeneratorEngine.Rod[6];
        for (int i = 0; i < 6; i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (stack.is(NuclearStorageModule.FUEL_ROD.get())) {
                rods[i] = new GeneratorEngine.Rod(FuelRodItem.energy(stack), FuelRodItem.life(stack));
            }
        }
        // Fuel generation and the paid shaft drive are autonomous; network RPM is
        // an output and must never be used as our own startup prerequisite.
        var result = GeneratorEngine.tick(stored, enabled, targetRpm, rods);
        boolean changed = stored != result.stored() || generated != result.generated() || running != result.running();
        stored = result.stored(); generated = result.generated(); activeRods = result.activeRods(); running = result.running();
        float outputSpeed = getGeneratedSpeed();
        if (Float.compare(lastPublishedSpeed, outputSpeed) != 0) {
            updateGeneratedRotation();
            lastPublishedSpeed = outputSpeed;
        }
        if (generated > 0 && net.neoforged.fml.ModList.get().isLoaded("mekanism")) MekHeatBridge.transferToNeighbors(this);
        for (int i = 0; i < 6; i++) if (rods[i] != null) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (rods[i].spent()) inventory.setStackInSlot(i, new ItemStack(NuclearStorageModule.SHELL.get()));
            else {
                if (FuelRodItem.energy(stack) != rods[i].energy) stack.set(NuclearStorageModule.ROD_ENERGY.get(), rods[i].energy);
                if (FuelRodItem.life(stack) != rods[i].life) stack.set(NuclearStorageModule.ROD_LIFE.get(), rods[i].life);
            }
            changed = true;
        }
        if (changed) setChanged();
    }
    @Override public float getGeneratedSpeed() { return running ? targetRpm : 0; }
    @Override public float calculateStressApplied() { return lastStressApplied = 0; }
    @Override public float calculateAddedStressCapacity() {
        return lastCapacityProvided = running ? GeneratorEngine.STRESS_PER_RPM : 0;
    }
    private void pushEnergy() {
        if (stored <= 0) return;
        Direction front = getBlockState().getValue(FuelRodStorageBlock.FACING);
        // Rotate the first face so a large consumer cannot permanently starve the others.
        for (int n = 0; n < 6 && stored > 0; n++) {
            Direction side = Direction.values()[(n + outputOffset) % 6];
            if (side == front || !level.hasChunkAt(worldPosition.relative(side))) continue;
            IEnergyStorage target = level.getCapability(Capabilities.EnergyStorage.BLOCK, worldPosition.relative(side), side.getOpposite());
            if (target == null || !target.canReceive()) continue;
            int offer = (int) Math.min(stored, Integer.MAX_VALUE);
            int accepted = Math.clamp(target.receiveEnergy(offer, false), 0, offer);
            if (accepted > 0) { stored -= accepted; setChanged(); }
        }
        outputOffset = (outputOffset + 1) % 6;
    }
    public void setControls(boolean enabled, int rpm) {
        this.enabled = enabled;
        targetRpm = Math.clamp(rpm, 0, 256);
        setChanged();
    }
    @Override protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putLong("StoredFE", stored); tag.putBoolean("Enabled", enabled); tag.putInt("TargetRPM", targetRpm);
        if (clientPacket) tag.putBoolean("Running", running);
        if (!clientPacket) tag.put("Inventory", inventory.serializeNBT(registries));
    }
    @Override protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        stored = Math.clamp(tag.getLong("StoredFE"), 0L, GeneratorEngine.CAPACITY);
        enabled = !tag.contains("Enabled") || tag.getBoolean("Enabled");
        targetRpm = tag.contains("TargetRPM") ? Math.clamp(tag.getInt("TargetRPM"), 0, 256)
            : tag.contains("MaxRPM") ? Math.clamp(tag.getInt("MaxRPM"), 0, 256) : 256;
        running = clientPacket && tag.getBoolean("Running");
        if (!clientPacket) lastPublishedSpeed = Float.NaN;
        if (!clientPacket && tag.contains("Inventory")) inventory.deserializeNBT(registries, tag.getCompound("Inventory"));
    }
    @Override public Component getDisplayName() { return Component.translatable("container.deepspacedeployer.fuel_rod_storage"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory playerInventory, Player player) { return new StorageMenu(id, playerInventory, this); }
}
