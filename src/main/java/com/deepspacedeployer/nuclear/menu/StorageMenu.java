package com.deepspacedeployer.nuclear.menu;

import com.deepspacedeployer.nuclear.NuclearStorageModule;
import com.deepspacedeployer.nuclear.block.FuelRodStorageBlockEntity;
import com.deepspacedeployer.nuclear.core.GeneratorEngine;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.*;

public final class StorageMenu extends AbstractContainerMenu {
    public static final int BUTTON_ENABLE = 1;
    public static final int BUTTON_DISABLE = 2;
    public static final int DATA_COUNT = 12;
    private final FuelRodStorageBlockEntity owner;
    private final ContainerLevelAccess access;
    private final ContainerData data;
    public StorageMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(id, inventory, null, new ItemStackHandler(6), new SimpleContainerData(DATA_COUNT));
        buffer.readBlockPos();
    }
    public StorageMenu(int id, Inventory inventory, FuelRodStorageBlockEntity be) {
        this(id, inventory, be, be.inventory, new ContainerData() {
            @Override public int getCount() { return DATA_COUNT; }
            @Override public void set(int index, int value) {}
            @Override public int get(int index) {
                if (index < 4) return chunk(be.stored, index);
                if (index < 6) return chunk(be.generated, index - 4);
                return switch (index) {
                    case 6 -> be.activeRods;
                    case 7 -> be.enabled ? 1 : 0;
                    case 8 -> be.targetRpm;
                    case 9 -> Math.min(65535, Math.round(Math.abs(be.getSpeed()) * 10));
                    case 10 -> be.running ? 1 : 0;
                    case 11 -> net.neoforged.fml.ModList.get().isLoaded("mekanism") ? 1 : 0;
                    default -> 0;
                };
            }
        });
    }
    private StorageMenu(int id, Inventory playerInventory, FuelRodStorageBlockEntity owner, IItemHandler slots, ContainerData data) {
        super(NuclearStorageModule.STORAGE_MENU.get(), id);
        this.owner = owner;
        this.data = data;
        access = owner == null ? ContainerLevelAccess.NULL : ContainerLevelAccess.create(owner.getLevel(), owner.getBlockPos());
        // Row-major order matches the engine's settlement order.
        for (int row = 0; row < 2; row++) for (int col = 0; col < 3; col++)
            addSlot(new SlotItemHandler(slots, row * 3 + col, 18 + col * 34, 35 + row * 36));
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            addSlot(new Slot(playerInventory, col + row * 9 + 9, 62 + col * 18, 160 + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(playerInventory, col, 62 + col * 18, 218));
        addDataSlots(data);
    }
    public static int chunk(long value, int index) { return (int) ((value >>> (index * 16)) & 0xFFFF); }
    public long stored() { return join(0, 4); }
    public int generated() { return (int) join(4, 2); }
    private long join(int offset, int count) {
        long value = 0;
        for (int i = 0; i < count; i++) value |= (long) (data.get(offset + i) & 0xFFFF) << (16 * i);
        return value;
    }
    public int activeRods() { return data.get(6); }
    public boolean enabled() { return data.get(7) != 0; }
    public int targetRpm() { return data.get(8); }
    public float rpm() { return (data.get(9) & 0xFFFF) / 10f; }
    public boolean running() { return data.get(10) != 0; }
    public double stressCapacity() { return running() ? GeneratorEngine.stressCapacity(targetRpm()) : 0; }
    public boolean hasHeatIntegration() { return data.get(11) != 0; }
    @Override public boolean stillValid(Player player) {
        return (owner == null || owner.getLevel().getBlockEntity(owner.getBlockPos()) == owner)
            && stillValid(access, player, NuclearStorageModule.STORAGE.get());
    }
    @Override public boolean clickMenuButton(Player player, int button) {
        if (owner == null || !stillValid(player)) return false;
        if (button == BUTTON_ENABLE) owner.setControls(true, owner.targetRpm);
        else if (button == BUTTON_DISABLE) owner.setControls(false, owner.targetRpm);
        else if (button >= 1000 && button <= 1256) owner.setControls(owner.enabled, button - 1000);
        else return false;
        broadcastChanges();
        return true;
    }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index < 6) {
            if (!moveItemStackTo(stack, 6, slots.size(), true)) return ItemStack.EMPTY;
        } else if (stack.is(NuclearStorageModule.FUEL_ROD.get())) {
            if (!moveItemStackTo(stack, 0, 6, false)) return ItemStack.EMPTY;
        } else if (index < 33) {
            if (!moveItemStackTo(stack, 33, 42, false)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, 6, 33, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}
