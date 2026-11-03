package com.deepspacedeployer.menu;

import com.deepspacedeployer.blockentity.MachineBlockEntity;
import com.deepspacedeployer.blockentity.MachineKind;
import com.deepspacedeployer.registry.ModMenus;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * 四种功能方块共用的菜单：机器自己的格子（收购站/核心的 9 个投料格等）+ 玩家背包 + 一组数据槽。
 *
 * <p>2026-11-02：银行卡整格删除（老板定：旧东西不继承）—— 机器不再需要卡，
 * 钱直接从操作玩家的账户扣。</p>
 *
 * <p>按钮全部走原版 clickMenuButton 通道：购买商品用 {@code 100 + 商品下标}。</p>
 */
public class MachineMenu extends AbstractContainerMenu {

    public static final int DATA_COUNT = 17;
    public static final int DATA_POS_X = 0;
    public static final int DATA_POS_Y = 1;
    public static final int DATA_POS_Z = 2;
    public static final int DATA_COMPANY = 3;
    public static final int DATA_ONLINE = 4;
    public static final int DATA_LOCAL_LOW = 5;
    public static final int DATA_LOCAL_HIGH = 6;
    public static final int DATA_HAS_ACCOUNT = 7;
    public static final int DATA_TIER = 8;
    public static final int DATA_REPUTATION = 9;
    /** 客户端数据同步完成的标记（防止用 (0,0,0) 去查方块实体） */
    public static final int DATA_SYNCED = 10;
    /** 有没有在地图上选过投放点 */
    public static final int DATA_TARGET_SET = 11;
    /** 收购站是不是自动收购（0 = 点击收购） */
    public static final int DATA_AUTO_SELL = 12;
    /** 工厂核心旁边有没有创造板条箱（= 材料无限 / 免费 / 秒装） */
    public static final int DATA_CREATIVE = 13;
    /** 收购站的头顶被方块挡住了（挡着就不工作，界面要提示玩家） */
    public static final int DATA_BLOCKED_ABOVE = 14;
    /** 收购投送机为什么不工作的原因码（0=正常） */
    public static final int DATA_IDLE_REASON = 15;
    /** 收购投送机的归属状态：0 = 未绑定，1 = 主人是查看者，2 = 主人是别人 */
    public static final int DATA_OWNER_STATE = 16;

    /** 购买商品的下标区间起点 */
    public static final int ACTION_BUY_BASE = 100;
    /** 选择蓝图：1000 + 下标（数量不限，不受界面动作区间影响） */
    public static final int ACTION_BLUEPRINT_BASE = 1000;
    /** 模块打印机：直接打印第 index 个预设模块 */
    public static final int ACTION_MODULE_PRINT_BASE = 1200;
    /** 一键组装（id = 2）。 */
    public static final int ACTION_ASSEMBLE = 2;
    /** 纯客户端界面动作的下界（服务端一律忽略）。 */
    public static final int ACTION_UI_BASE = 150;

    /** 玩家背包起点 */
    private static final int PLAYER_INV_Y = 186;
    private static final int PLAYER_INV_X = 63;

    private final MachineKind kind;
    private final ContainerData data;
    private final int machineSlotCount;

    /** 只有服务端有值 */
    private final MachineBlockEntity blockEntity;

    public MachineMenu(MenuType<MachineMenu> type, int windowId, Inventory playerInventory,
                       MachineBlockEntity blockEntity) {
        super(type, windowId);
        this.kind = blockEntity.kind();
        this.blockEntity = blockEntity;
        this.data = blockEntity.createDataAccess(playerInventory.player);
        this.machineSlotCount = slotCountFor(this.kind);
        setupSlots(playerInventory, blockEntity);
    }

    private MachineMenu(MenuType<MachineMenu> type, int windowId, Inventory playerInventory, MachineKind kind,
                        Container container, ContainerData data) {
        super(type, windowId);
        this.kind = kind;
        this.blockEntity = null;
        this.data = data;
        this.machineSlotCount = slotCountFor(kind);
        setupSlots(playerInventory, container);
    }

    /** 客户端：方块实体还没同步过来，先给个空容器，数据槽等服务器推送 */
    public static MachineMenu forClient(int windowId, Inventory playerInventory, MachineKind kind) {
        return new MachineMenu(ModMenus.get(kind), windowId, playerInventory, kind,
                new SimpleContainer(slotCountFor(kind)), new SimpleContainerData(DATA_COUNT));
    }

    /** 机器内部格数（卡槽已删，0 号就是投料格） */
    private static int slotCountFor(MachineKind kind) {
        return switch (kind) {
            case TERMINAL, MODULE_PRINTER -> 0;
            case BUYER -> MachineBlockEntity.INPUT_SLOTS;
            case CORE -> MachineBlockEntity.INPUT_SLOTS + 1;
            case MARKET -> 3;
        };
    }

    private void setupSlots(Inventory playerInventory, Container container) {
        // 收购站 / 工厂核心：9 个输入格（3×3）
        if (this.kind == MachineKind.BUYER || this.kind == MachineKind.CORE) {
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 3; col++) {
                    int index = MachineBlockEntity.SLOT_INPUT_START + col + row * 3;
                    this.addSlot(new Slot(container, index, 8 + col * 18, 20 + row * 18));
                }
            }
        }

        // 工厂核心：剪贴板格
        if (this.kind == MachineKind.CORE) {
            this.addSlot(new Slot(container, MachineBlockEntity.SLOT_CLIPBOARD, 245, 44) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return com.deepspacedeployer.integration.CreateClipboardBridge.isClipboard(stack);
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }
            });
        }

        // 寄售市场：待售格 / 以物易物需求格 / 取货格
        if (this.kind == MachineKind.MARKET) {
            this.addSlot(new Slot(container, MachineBlockEntity.SLOT_MARKET_SELL, 200, 26));
            this.addSlot(new Slot(container, MachineBlockEntity.SLOT_MARKET_BARTER, 200, 46));
            this.addSlot(new Slot(container, MachineBlockEntity.SLOT_MARKET_COLLECT, 222, 66) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    // 取货格只出不进
                    return false;
                }
            });
        }

        // 玩家背包 3×9
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9,
                        PLAYER_INV_X + col * 18, PLAYER_INV_Y + row * 18));
            }
        }
        // 快捷栏
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, PLAYER_INV_X + col * 18, PLAYER_INV_Y + 58));
        }

        this.addDataSlots(this.data);
    }

    public MachineKind kind() {
        return kind;
    }

    public int machineSlotCount() {
        return machineSlotCount;
    }

    public int dataValue(int index) {
        return this.data.get(index);
    }

    /** 当前查看者在机器所属公司的账户余额 */
    public long localBalance() {
        long low = this.data.get(DATA_LOCAL_LOW) & 0xFFFFFFFFL;
        long high = (long) this.data.get(DATA_LOCAL_HIGH) << 32;
        return high | low;
    }

    public boolean hasAccount() {
        return this.data.get(DATA_HAS_ACCOUNT) != 0;
    }

    /** 机器能不能用（2026-11-02 起恒为 true：不再需要插卡） */
    public boolean online() {
        return this.data.get(DATA_ONLINE) != 0;
    }

    public int tierRank() {
        return this.data.get(DATA_TIER);
    }

    public int reputation() {
        return this.data.get(DATA_REPUTATION);
    }

    /** 有没有选过投放点 */
    public boolean hasAssemblyTarget() {
        return this.data.get(DATA_TARGET_SET) != 0;
    }

    /** 收购站是不是自动收购 */
    public boolean autoSell() {
        return this.data.get(DATA_AUTO_SELL) != 0;
    }

    /** 工厂核心旁边有没有创造板条箱（材料无限 / 免费 / 秒装） */
    public boolean creative() {
        return this.data.get(DATA_CREATIVE) != 0;
    }

    /** 收购站的头顶被方块挡住了吗。 */
    public boolean blockedAbove() {
        return this.data.get(DATA_BLOCKED_ABOVE) != 0;
    }

    /** 收购投送机为什么不工作的原因码（0 = 正常） */
    public int idleReason() {
        return this.data.get(DATA_IDLE_REASON);
    }

    /** 收购投送机的归属：0 = 未绑定，1 = 我是主人，2 = 主人是别人 */
    public int ownerState() {
        return this.data.get(DATA_OWNER_STATE);
    }

    /** 界面上的按钮：服务端在这里分派 */
    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (this.blockEntity != null) {
            return this.blockEntity.handleButton(player, id);
        }
        return false;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index < this.machineSlotCount) {
            // 方块内部 → 背包
            if (!this.moveItemStackTo(stack, this.machineSlotCount, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (this.kind == MachineKind.CORE
                && com.deepspacedeployer.integration.CreateClipboardBridge.isClipboard(stack)
                && this.machineSlotCount > MachineBlockEntity.INPUT_SLOTS
                && this.slots.get(MachineBlockEntity.INPUT_SLOTS).getItem().isEmpty()) {
            if (!this.moveItemStackTo(stack, MachineBlockEntity.INPUT_SLOTS,
                    MachineBlockEntity.INPUT_SLOTS + 1, false)) {
                return ItemStack.EMPTY;
            }
        } else if (this.machineSlotCount > 0) {
            // 背包 → 机器格子（收购站/核心的投料格）
            if (!this.moveItemStackTo(stack, 0, this.machineSlotCount, false)) {
                return ItemStack.EMPTY;
            }
        } else if (index < 27) {
            if (!this.moveItemStackTo(stack, 27, this.slots.size(), false)) {
                return ItemStack.EMPTY;
            }
        } else if (!this.moveItemStackTo(stack, 0, 27, false)) {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    /** 距离校验：8 格以内（位置从数据槽取，客户端也有） */
    @Override
    public boolean stillValid(Player player) {
        double x = this.data.get(DATA_POS_X) + 0.5D;
        double y = this.data.get(DATA_POS_Y) + 0.5D;
        double z = this.data.get(DATA_POS_Z) + 0.5D;
        double dx = player.getX() - x;
        double dy = player.getY() - y;
        double dz = player.getZ() - z;
        return dx * dx + dy * dy + dz * dz <= 64.0D;
    }
}
