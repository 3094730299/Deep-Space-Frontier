package com.deepspacedeployer.nuclear;

import com.deepspacedeployer.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.SlotItemHandler;

/** 核燃料棒存储仓界面：6 个燃料槽 + 数据槽（电力/发电状态/转速）。 */
public class NuclearFuelStorageMenu extends AbstractContainerMenu {

    private final NuclearFuelStorageBlockEntity storage;
    private final net.minecraft.world.inventory.ContainerData data;

    public NuclearFuelStorageMenu(int id, Inventory inventory, FriendlyByteBuf buf) {
        this(id, inventory, lookup(inventory, buf.readBlockPos()));
    }

    private static NuclearFuelStorageBlockEntity lookup(Inventory inventory, BlockPos pos) {
        if (inventory.player.level().getBlockEntity(pos) instanceof NuclearFuelStorageBlockEntity storage) {
            return storage;
        }
        return null;
    }

    public NuclearFuelStorageMenu(int id, Inventory inventory, NuclearFuelStorageBlockEntity storage) {
        super(ModMenus.NUCLEAR_FUEL_STORAGE.get(), id);
        this.storage = storage;

        if (storage != null) {
            for (int i = 0; i < NuclearFuelStorageBlockEntity.SLOT_COUNT; i++) {
                int col = i % 3;
                int row = i / 3;
                this.addSlot(new SlotItemHandler(storage.rods(), i, 44 + col * 24, 20 + row * 24));
            }
            this.data = storage;
            this.addDataSlots(storage);
        } else {
            // 客户端查不到方块实体时给个空容器，界面仍然能画
            net.neoforged.neoforge.items.ItemStackHandler empty =
                    new net.neoforged.neoforge.items.ItemStackHandler(NuclearFuelStorageBlockEntity.SLOT_COUNT);
            for (int i = 0; i < NuclearFuelStorageBlockEntity.SLOT_COUNT; i++) {
                this.addSlot(new SlotItemHandler(empty, i, 44 + (i % 3) * 24, 20 + (i / 3) * 24));
            }
            net.minecraft.world.inventory.ContainerData fallback =
                    new net.minecraft.world.inventory.SimpleContainerData(6);
            this.data = fallback;
            this.addDataSlots(fallback);
        }

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(inventory, col, 8 + col * 18, 142));
        }
    }

    /** 读取服务端同步下来的界面数据（客户端只读） */
    public int data(int index) {
        return this.data == null ? 0 : this.data.get(index);
    }

    public NuclearFuelStorageBlockEntity storage() {
        return this.storage;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack result = ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        if (slot != null && slot.hasItem()) {
            ItemStack stack = slot.getItem();
            result = stack.copy();
            int machineSlots = NuclearFuelStorageBlockEntity.SLOT_COUNT;
            if (index < machineSlots) {
                if (!this.moveItemStackTo(stack, machineSlots, this.slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
            } else if (!this.moveItemStackTo(stack, 0, machineSlots, false)) {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
        }
        return result;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }
}
