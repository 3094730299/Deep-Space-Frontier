package com.deepspacedeployer.menu;

import com.deepspacedeployer.blockentity.CurrencyBankBlockEntity;
import com.deepspacedeployer.economy.PlayerAccounts;
import com.deepspacedeployer.registry.ModItems;
import com.deepspacedeployer.registry.ModMenus;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * 深空货币银行菜单：<b>1 个现金槽 + 玩家背包</b>（P2 账户制，银行卡槽已删）。
 *
 * <ul>
 *   <li>槽 0 = 现金槽（只收实体币）；</li>
 *   <li>槽 1~36 = 玩家背包 3×9 + 快捷栏（底对齐）。</li>
 * </ul>
 *
 * <p><b>现金槽是每份菜单自己的 1 格缓冲</b>，不是方块实体的共享库存：放进去的东西
 * 下一次 {@link #broadcastChanges()} 就换算成金额进<b>本人</b>账户。这样两个玩家同时
 * 开同一台银行也不会互相抢钱，方块被拆也不会掉出钱。</p>
 *
 * <p>结算放在 tick 而不是 {@code Slot#set} 里，避免在点击处理中间清空槽位造成复制/吞物品。</p>
 */
public class CurrencyBankMenu extends AbstractContainerMenu {

    public static final int CASH_SLOTS = 1;

    private static final int PLAYER_INV_START = CASH_SLOTS;
    private static final int PLAYER_MAIN_START = CASH_SLOTS;
    private static final int PLAYER_HOTBAR_START = CASH_SLOTS + 27;

    /** 现金槽坐标（相对 image 左上角） */
    public static final int CASH_SLOT_X = 20;
    public static final int CASH_SLOT_Y = 52;

    /** 玩家背包坐标：3×9 + 快捷栏，底对齐 */
    public static final int PLAYER_INV_X = 79;
    public static final int PLAYER_MAIN_Y = 160;
    public static final int PLAYER_HOTBAR_Y = 214;

    /** 现金缓冲：每份菜单独立，服务端/客户端各一个。 */
    private final Container cash = new SimpleContainer(CASH_SLOTS);
    /** 服务端才有；客户端为 null。 */
    private final CurrencyBankBlockEntity bank;
    private final Player owner;

    /** 上次推给客户端的余额，用来判断要不要重发（避免每 tick 发包）。 */
    private long shownBalance = Long.MIN_VALUE;

    /** 服务端：接方块实体。 */
    public CurrencyBankMenu(int windowId, Inventory playerInventory, CurrencyBankBlockEntity bank) {
        super(ModMenus.CURRENCY_BANK.get(), windowId);
        this.bank = bank;
        this.owner = playerInventory.player;
        setupSlots(playerInventory);
    }

    /** 客户端：余额靠 {@code BankStatePayload} 同步。 */
    public CurrencyBankMenu(int windowId, Inventory playerInventory) {
        super(ModMenus.CURRENCY_BANK.get(), windowId);
        this.bank = null;
        this.owner = playerInventory.player;
        setupSlots(playerInventory);
    }

    private void setupSlots(Inventory playerInventory) {
        this.addSlot(new CashSlot(this.cash, 0, CASH_SLOT_X, CASH_SLOT_Y));

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9,
                        PLAYER_INV_X + col * 18, PLAYER_MAIN_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, PLAYER_INV_X + col * 18, PLAYER_HOTBAR_Y));
        }
    }

    @Override
    public void broadcastChanges() {
        // 服务端每 tick 一次：现金槽自动入库 + 余额变化时推状态
        if (this.bank != null && this.owner instanceof ServerPlayer player) {
            long added = depositCashSlot(player);
            long balance = PlayerAccounts.get(player.serverLevel()).get(player.getUUID());
            if (added > 0L || balance != this.shownBalance) {
                this.shownBalance = balance;
                this.bank.sendTo(player);
            }
        }
        super.broadcastChanges();
    }

    /** 把现金槽里的东西换成金额进账户；返回实际入账金额。 */
    private long depositCashSlot(ServerPlayer player) {
        long value = CurrencyBankBlockEntity.cashValue(this.cash.getItem(0));
        if (value <= 0L || this.bank == null) {
            return 0L;
        }
        this.cash.setItem(0, ItemStack.EMPTY);
        return this.bank.deposit(player, value);
    }

    @Override
    public void removed(Player player) {
        // 关界面那一刻槽里有残钱也要进账户，不能凭空消失
        if (this.bank != null && player instanceof ServerPlayer serverPlayer) {
            if (depositCashSlot(serverPlayer) > 0L) {
                this.bank.sendTo(serverPlayer);
            }
        }
        super.removed(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index < CASH_SLOTS) {
            if (!this.moveItemStackTo(stack, PLAYER_INV_START, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (ModItems.currencyOf(stack) != null) {
            // 背包里的实体币优先塞进现金槽（下一 tick 自动入库）
            if (!this.moveItemStackTo(stack, 0, CASH_SLOTS, false)) {
                return ItemStack.EMPTY;
            }
        } else if (index < PLAYER_HOTBAR_START) {
            if (!this.moveItemStackTo(stack, PLAYER_HOTBAR_START, this.slots.size(), false)) {
                return ItemStack.EMPTY;
            }
        } else if (!this.moveItemStackTo(stack, PLAYER_MAIN_START, PLAYER_HOTBAR_START, false)) {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return this.bank == null || this.bank.stillValidFor(player);
    }

    /** 现金槽：只收实体币，一叠最多 100。 */
    private static final class CashSlot extends Slot {

        private CashSlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return ModItems.currencyOf(stack) != null;
        }

        @Override
        public int getMaxStackSize() {
            return 100;
        }
    }
}
