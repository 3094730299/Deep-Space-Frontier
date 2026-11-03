package com.deepspacedeployer.client;

import com.deepspacedeployer.nuclear.NuclearFuelStorageBlockEntity;
import com.deepspacedeployer.nuclear.NuclearFuelStorageMenu;
import com.deepspacedeployer.nuclear.NuclearTogglePayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

/** 核燃料棒存储仓界面：电力条 + 6 槽 + 开关 + 状态行。 */
public class NuclearFuelStorageScreen extends AbstractContainerScreen<NuclearFuelStorageMenu> {

    private static final int PANEL = 0xCC101418;
    private static final int BAR_BG = 0xFF1E2429;
    private static final int BAR_FG = 0xFF54D07A;
    private static final int TEXT = 0xFFE8F0E8;

    public NuclearFuelStorageScreen(NuclearFuelStorageMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = 166;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics, mouseX, mouseY, partialTick);
        super.render(graphics, mouseX, mouseY, partialTick);
        this.renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void init() {
        super.init();
        this.addRenderableWidget(Button.builder(Component.literal("开/关"), b -> {
            if (this.menu.storage() != null) {
                PacketDistributor.sendToServer(new NuclearTogglePayload(this.menu.storage().getBlockPos()));
            }
        }).bounds(this.leftPos + 120, this.topPos + 16, 48, 16).build());
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        graphics.fill(x, y, x + this.imageWidth, y + this.imageHeight, PANEL);

        // 电力条
        long energy = energy(mouseX);
        graphics.fill(x + 12, y + 16, x + 20, y + 72, BAR_BG);
        double ratio = (double) energy / (double) NuclearFuelStorageBlockEntity.ENERGY_CAPACITY;
        int filled = (int) Math.round(ratio * 56);
        graphics.fill(x + 12, y + 72 - filled, x + 20, y + 72, BAR_FG);

        // 状态文字
        Component energyText = Component.literal(formatEnergy(energy) + " FE");
        graphics.drawString(this.font, energyText, x + 30, y + 18, TEXT, false);
        Component rodsText = Component.literal("燃料棒: " + data(3));
        graphics.drawString(this.font, rodsText, x + 30, y + 32, TEXT, false);
        Component speedText = Component.literal("转速: " + (data(4) / 100.0F) + " RPM");
        graphics.drawString(this.font, speedText, x + 30, y + 46, TEXT, false);
        Component stateText = Component.literal(data(5) == 1 ? "发电中" : (data(2) == 1 ? "待机" : "已关闭"));
        graphics.drawString(this.font, stateText, x + 30, y + 60, TEXT, false);

        this.renderPlayerInventory(graphics, x, y);
    }

    private void renderPlayerInventory(GuiGraphics graphics, int x, int y) {
        for (int i = 0; i < 3; i++) {
            graphics.fill(x + 8, y + 84 + i * 18, x + 8 + 162, y + 84 + i * 18 + 18, 0x33FFFFFF);
        }
        graphics.fill(x + 8, y + 142, x + 8 + 162, y + 142 + 18, 0x33FFFFFF);
    }

    private int data(int index) {
        return this.menu.data(index);
    }

    private long energy(int mouseX) {
        long low = data(0) & 0xFFFFFFFFL;
        long high = data(1);
        return (high << 32) | low;
    }

    private static String formatEnergy(long energy) {
        if (energy >= 1_000_000_000L) {
            return String.format("%.2fG", energy / 1_000_000_000.0D);
        }
        if (energy >= 1_000_000L) {
            return String.format("%.2fM", energy / 1_000_000.0D);
        }
        return String.valueOf(energy);
    }
}
