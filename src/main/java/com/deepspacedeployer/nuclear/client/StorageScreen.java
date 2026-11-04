package com.deepspacedeployer.nuclear.client;

import com.deepspacedeployer.nuclear.core.GeneratorEngine;
import com.deepspacedeployer.nuclear.item.FuelRodItem;
import com.deepspacedeployer.nuclear.menu.StorageMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import java.util.Locale;

public final class StorageScreen extends AbstractContainerScreen<StorageMenu> {
    private Button toggle;
    private SpeedSlider slider;
    public StorageScreen(StorageMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 284; imageHeight = 240;
        inventoryLabelX = 62; inventoryLabelY = 148;
    }
    private static Component text(String key, Object... args) { return Component.translatable("gui.deepspacedeployer." + key, args); }
    private static String number(long n) { return String.format(Locale.ROOT, "%,d", n); }
    private static String stressNumber(double n) {
        return n == Math.rint(n) ? number((long) n) : String.format(Locale.ROOT, "%,.1f", n);
    }
    @Override protected void init() {
        super.init();
        toggle = addRenderableWidget(Button.builder(toggleLabel(), button ->
            send(menu.enabled() ? StorageMenu.BUTTON_DISABLE : StorageMenu.BUTTON_ENABLE))
            .bounds(leftPos + 122, topPos + 99, 147, 20).build());
        slider = addRenderableWidget(new SpeedSlider(leftPos + 122, topPos + 123, 147));
        slider.setTooltip(Tooltip.create(text("controls_hint")));
    }
    private void send(int button) { if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button); }
    private Component toggleLabel() { return text(menu.enabled() ? "turn_off" : "turn_on"); }
    @Override protected void containerTick() {
        super.containerTick();
        toggle.setMessage(toggleLabel());
        if (!slider.isFocused()) slider.sync(menu.targetRpm());
    }
    @Override protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF121B24);
        g.fill(x + 2, y + 2, x + imageWidth - 2, y + imageHeight - 2, 0xFF263442);
        g.fill(x + 8, y + 21, x + 112, y + 112, 0xFF18232E);
        for (int row = 0; row < 2; row++) for (int col = 0; col < 3; col++) {
            int sx = x + 18 + col * 34, sy = y + 35 + row * 36;
            g.fill(sx - 1, sy - 1, sx + 17, sy + 17, 0xFF080F16);
            ItemStack stack = menu.getSlot(row * 3 + col).getItem();
            double energy = stack.getItem() instanceof FuelRodItem ? (double) FuelRodItem.energy(stack) / GeneratorEngine.ROD_ENERGY : 0;
            double life = stack.getItem() instanceof FuelRodItem ? (double) FuelRodItem.life(stack) / GeneratorEngine.ROD_LIFE : 0;
            bar(g, sx, sy + 19, 16, 3, energy, 0xFF58DA89);
            bar(g, sx, sy + 24, 16, 3, life, 0xFF57ACF2);
        }
        bar(g, x + 15, y + 126, 90, 12, (double) menu.stored() / GeneratorEngine.CAPACITY, 0xFFE7BB55);
        for (int i = 6; i < menu.slots.size(); i++) {
            var slot = menu.slots.get(i);
            g.fill(x + slot.x - 1, y + slot.y - 1, x + slot.x + 17, y + slot.y + 17, 0xFF536878);
            g.fill(x + slot.x, y + slot.y, x + slot.x + 16, y + slot.y + 16, 0xFF101923);
        }
    }
    private static void bar(GuiGraphics g, int x, int y, int width, int height, double progress, int color) {
        g.fill(x, y, x + width, y + height, 0xFF0D151D);
        g.fill(x, y, x + (int) Math.round(width * Math.clamp(progress, 0, 1)), y + height, color);
    }
    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 10, 7, 0xF0F5FA, false);
        g.drawString(font, text("fuel_rod_storage.fuel_rods"), 16, 23, 0xB5CADA, false);
        g.drawString(font, text("energy"), 15, 114, 0xE7BB55, false);
        g.drawString(font, Component.literal(String.format(Locale.ROOT, "%.2f%%", 100.0 * menu.stored() / GeneratorEngine.CAPACITY)), 15, 141, 0xE7BB55, false);
        g.drawString(font, text("generation", number(menu.generated())), 122, 25, 0x58DA89, false);
        g.drawString(font, text("active_rods", menu.activeRods()), 122, 40, 0xD8E4EE, false);
        g.drawString(font, text("input_speed", String.format(Locale.ROOT, "%.1f", menu.rpm())), 122, 55, 0xD8E4EE, false);
        g.drawString(font, text("stress_capacity", stressNumber(menu.stressCapacity())), 122, 70, 0xD8E4EE, false);
        String heat = !menu.hasHeatIntegration() ? "heat_unavailable" : menu.generated() > 0 ? "heat_on" : "heat_off";
        g.drawString(font, text(heat), 122, 85, 0xD8E4EE, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xD8E4EE, false);
    }
    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        if (isHovering(122, 70, 147, 10, mouseX, mouseY))
            g.renderTooltip(font, text(menu.running() ? "shaft_on" : "shaft_off"), mouseX, mouseY);
        if (isHovering(15, 126, 90, 22, mouseX, mouseY))
            g.renderTooltip(font, text("energy_value", number(menu.stored()), number(GeneratorEngine.CAPACITY)), mouseX, mouseY);
        for (int i = 0; i < 6; i++) {
            int sx = 18 + i % 3 * 34, sy = 35 + i / 3 * 36;
            ItemStack stack = menu.getSlot(i).getItem();
            if (!(stack.getItem() instanceof FuelRodItem)) continue;
            if (isHovering(sx, sy + 18, 16, 5, mouseX, mouseY)) g.renderTooltip(font,
                text("rod_energy", String.format(Locale.ROOT, "%.3f", 100.0 * FuelRodItem.energy(stack) / GeneratorEngine.ROD_ENERGY)), mouseX, mouseY);
            if (isHovering(sx, sy + 24, 16, 4, mouseX, mouseY)) g.renderTooltip(font,
                text("rod_life", String.format(Locale.ROOT, "%.3f", 100.0 * FuelRodItem.life(stack) / GeneratorEngine.ROD_LIFE)), mouseX, mouseY);
        }
    }
    private final class SpeedSlider extends AbstractSliderButton {
        SpeedSlider(int x, int y, int width) { super(x, y, width, 20, Component.empty(), menu.targetRpm() / 256.0); updateMessage(); }
        void sync(int rpm) { value = rpm / 256.0; updateMessage(); }
        @Override protected void updateMessage() { setMessage(text("speed_limit", (int) Math.round(value * 256))); }
        @Override protected void applyValue() { send(1000 + (int) Math.round(value * 256)); }
    }
}
