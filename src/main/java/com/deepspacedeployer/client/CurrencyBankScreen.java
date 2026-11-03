package com.deepspacedeployer.client;

import com.deepspacedeployer.menu.CurrencyBankMenu;
import com.deepspacedeployer.net.BankStatePayload;
import com.deepspacedeployer.net.CurrencyBankPayload;
import com.deepspacedeployer.registry.ModItems;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 深空货币银行界面（P2 账户制）：<b>余额 + 现金槽 + 三个快捷按钮 + 转账</b>。
 *
 * <p>整页只有一个视图，没有子页、没有卡表、没有挂失：</p>
 * <pre>
 *   我的账户 / 余额: X 元
 *   [现金槽] 放进去自动存入 · 手上现金: X 元
 *   [全部存入] [取出 100] [取出全部]
 *   转账给: [玩家名] 金额: [___] [转账]
 *   （下方固定是玩家背包）
 * </pre>
 *
 * <p>余额只由 {@link BankStatePayload} 推下来；按钮可用性跟着余额走，
 * 其余校验（金额、目标、余额）在服务端重做一遍。</p>
 */
public class CurrencyBankScreen extends AbstractContainerScreen<CurrencyBankMenu> {

    private static final int PANEL = 0xFF202636;
    private static final int SLOT_BG = 0xFF0B1020;
    private static final int SLOT_LINE = 0xFF4A5568;
    private static final int GOLD = 0xFFFFD166;
    private static final int DIM = 0xFF9AA4B2;
    private static final int TEXT = 0xFFE8F4FF;

    /** 按钮行 / 转账行的纵向位置（相对 image 左上角） */
    private static final int BUTTON_ROW_Y = 92;
    private static final int TRANSFER_ROW_Y = 116;
    private static final int STATUS_Y = 146;

    private EditBox targetBox;
    private EditBox amountBox;
    private Button withdraw100Button;
    private Button withdrawAllButton;
    private Button transferButton;

    private String status = "";

    public CurrencyBankScreen(CurrencyBankMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 320;
        this.imageHeight = 240;
        this.titleLabelY = -1000;      // 自己画页面标题
        this.inventoryLabelY = -1000;  // 背包不画标题
    }

    @Override
    protected void init() {
        super.init();
        int x = this.leftPos;
        int y = this.topPos;

        this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.deepspacedeployer.bank_deposit_all"),
                        b -> submitDepositAll())
                .bounds(x + 20, y + BUTTON_ROW_Y, 92, 18).build());

        this.withdraw100Button = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.deepspacedeployer.bank_withdraw_100"),
                        b -> submitWithdraw(100L))
                .bounds(x + 118, y + BUTTON_ROW_Y, 92, 18).build());

        this.withdrawAllButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.deepspacedeployer.bank_withdraw_all"),
                        b -> submitWithdrawAll())
                .bounds(x + 216, y + BUTTON_ROW_Y, 84, 18).build());

        this.targetBox = new EditBox(this.font, x + 20, y + TRANSFER_ROW_Y, 140, 18,
                Component.translatable("gui.deepspacedeployer.bank_target_hint"));
        this.targetBox.setMaxLength(64);
        this.targetBox.setHint(Component.translatable("gui.deepspacedeployer.bank_target_hint"));
        this.addRenderableWidget(this.targetBox);

        this.amountBox = new EditBox(this.font, x + 166, y + TRANSFER_ROW_Y, 76, 18,
                Component.translatable("gui.deepspacedeployer.bank_amount_hint"));
        this.amountBox.setMaxLength(18);
        this.amountBox.setValue("100");
        this.amountBox.setHint(Component.translatable("gui.deepspacedeployer.bank_amount_hint"));
        this.addRenderableWidget(this.amountBox);

        this.transferButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.deepspacedeployer.bank_transfer_button"),
                        b -> submitTransfer())
                .bounds(x + 248, y + TRANSFER_ROW_Y, 52, 18).build());

        this.setInitialFocus(this.amountBox);
        refreshButtons();
    }

    // ---------------- 数据 ----------------

    private static long balance() {
        BankStatePayload state = BankStateClient.get();
        return state == null ? 0L : state.balance();
    }

    /** 手上所有实体币的面额合计（每帧扫 36 格，够便宜）。 */
    private long heldCash() {
        if (this.minecraft == null || this.minecraft.player == null) {
            return 0L;
        }
        long total = 0L;
        var inventory = this.minecraft.player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            var currency = ModItems.currencyOf(stack);
            if (currency != null) {
                total += (long) currency.value() * stack.getCount();
            }
        }
        return total;
    }

    private void refreshButtons() {
        long balance = balance();
        if (this.withdraw100Button != null) {
            this.withdraw100Button.active = balance >= 100L;
        }
        if (this.withdrawAllButton != null) {
            this.withdrawAllButton.active = balance > 0L;
        }
        if (this.transferButton != null) {
            this.transferButton.active = balance > 0L;
        }
    }

    // ---------------- 操作 ----------------

    private void submitDepositAll() {
        this.status = "";
        PacketDistributor.sendToServer(new CurrencyBankPayload(
                CurrencyBankPayload.ACTION_DEPOSIT_ALL, 0L, ""));
    }

    private void submitWithdraw(long amount) {
        if (balance() <= 0L) {
            this.status = Component.translatable(
                    "msg.deepspacedeployer.bank_insufficient_balance").getString();
            return;
        }
        this.status = "";
        PacketDistributor.sendToServer(new CurrencyBankPayload(
                CurrencyBankPayload.ACTION_WITHDRAW, amount, ""));
    }

    private void submitWithdrawAll() {
        this.status = "";
        PacketDistributor.sendToServer(new CurrencyBankPayload(
                CurrencyBankPayload.ACTION_WITHDRAW_ALL, 0L, ""));
    }

    private void submitTransfer() {
        long amount = readLong(this.amountBox);
        String target = this.targetBox.getValue().trim();
        if (target.isEmpty()) {
            this.status = Component.translatable("msg.deepspacedeployer.bank_need_target").getString();
            return;
        }
        if (amount <= 0L) {
            this.status = Component.translatable("msg.deepspacedeployer.bank_amount_invalid").getString();
            return;
        }
        if (amount > balance()) {
            this.status = Component.translatable(
                    "msg.deepspacedeployer.bank_insufficient_balance").getString();
            return;
        }
        this.status = "";
        PacketDistributor.sendToServer(new CurrencyBankPayload(
                CurrencyBankPayload.ACTION_TRANSFER, amount, target));
    }

    private static long readLong(EditBox box) {
        try {
            return Long.parseLong(box.getValue().trim());
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    /** 服务端推了新的余额：刷新按钮，清掉过期提示。 */
    public void onBankStateUpdate() {
        refreshButtons();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics, mouseX, mouseY, partialTick);
        super.render(graphics, mouseX, mouseY, partialTick);

        int x = this.leftPos;
        int y = this.topPos;

        graphics.drawCenteredString(this.font,
                Component.translatable("gui.deepspacedeployer.bank_title"),
                x + this.imageWidth / 2, y + 6, 0xFFFFFF);

        graphics.drawString(this.font,
                Component.translatable("gui.deepspacedeployer.bank_my_account"), x + 20, y + 22, DIM, false);
        graphics.drawString(this.font,
                Component.translatable("gui.deepspacedeployer.bank_balance", money(balance())),
                x + 20, y + 33, GOLD, false);

        graphics.drawString(this.font,
                Component.translatable("gui.deepspacedeployer.bank_cash_slot"), x + 44, y + 54, TEXT, false);
        graphics.drawString(this.font,
                Component.translatable("gui.deepspacedeployer.bank_cash_held", money(heldCash())),
                x + 44, y + 66, DIM, false);
        graphics.drawString(this.font,
                Component.translatable("gui.deepspacedeployer.bank_cash_rule"), x + 20, y + 78, DIM, false);

        if (!this.status.isEmpty()) {
            drawCenteredFit(graphics, this.status, x + this.imageWidth / 2, y + STATUS_Y, GOLD);
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        graphics.fill(x, y, x + this.imageWidth, y + this.imageHeight, 0xF0101018);
        graphics.fill(x + 1, y + 1, x + this.imageWidth - 1, y + this.imageHeight - 1, PANEL);
        graphics.fill(x + 1, y + 15, x + this.imageWidth - 1, y + 16, 0xFF54C8FF);
        graphics.fill(x + 20, y + 110, x + this.imageWidth - 20, y + 111, 0xFF3A4557);

        drawSlotFrame(graphics, x + CurrencyBankMenu.CASH_SLOT_X, y + CurrencyBankMenu.CASH_SLOT_Y);

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                drawSlotFrame(graphics, x + CurrencyBankMenu.PLAYER_INV_X + col * 18,
                        y + CurrencyBankMenu.PLAYER_MAIN_Y + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            drawSlotFrame(graphics, x + CurrencyBankMenu.PLAYER_INV_X + col * 18,
                    y + CurrencyBankMenu.PLAYER_HOTBAR_Y);
        }
    }

    private void drawSlotFrame(GuiGraphics graphics, int x, int y) {
        graphics.fill(x, y, x + 18, y + 18, SLOT_BG);
        graphics.fill(x, y, x + 18, y + 1, SLOT_LINE);
        graphics.fill(x, y + 17, x + 18, y + 18, SLOT_LINE);
        graphics.fill(x, y, x + 1, y + 18, SLOT_LINE);
        graphics.fill(x + 17, y, x + 18, y + 18, SLOT_LINE);
    }

    private void drawCenteredFit(GuiGraphics graphics, String text, int centerX, int y, int color) {
        int max = this.imageWidth - 20;
        if (this.font.width(text) > max) {
            text = this.font.plainSubstrByWidth(text, max - 4) + "…";
        }
        graphics.drawCenteredString(this.font, Component.literal(text), centerX, y, color);
    }

    /** 1234567 → 1,234,567 */
    private static String money(long value) {
        String digits = Long.toString(Math.abs(value));
        StringBuilder out = new StringBuilder(digits.length() + digits.length() / 3);
        for (int i = 0; i < digits.length(); i++) {
            if (i > 0 && (digits.length() - i) % 3 == 0) {
                out.append(',');
            }
            out.append(digits.charAt(i));
        }
        return value < 0L ? "-" + out : out.toString();
    }
}
