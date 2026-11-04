package com.deepspacedeployer.nuclear.item;

import com.deepspacedeployer.nuclear.NuclearStorageModule;
import com.deepspacedeployer.nuclear.core.GeneratorEngine;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import java.util.List;

public final class FuelRodItem extends Item {
    public FuelRodItem(Properties properties) { super(properties); }
    public static long energy(ItemStack stack) {
        return Math.clamp(stack.getOrDefault(NuclearStorageModule.ROD_ENERGY.get(), GeneratorEngine.ROD_ENERGY), 0L, GeneratorEngine.ROD_ENERGY);
    }
    public static int life(ItemStack stack) {
        return Math.clamp(stack.getOrDefault(NuclearStorageModule.ROD_LIFE.get(), GeneratorEngine.ROD_LIFE), 0, GeneratorEngine.ROD_LIFE);
    }
    @Override public boolean isBarVisible(ItemStack stack) { return true; }
    @Override public int getBarWidth(ItemStack stack) { return (int) Math.round(13.0 * energy(stack) / GeneratorEngine.ROD_ENERGY); }
    @Override public int getBarColor(ItemStack stack) { return 0x55DD88; }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.nuclearstorage.rod_energy", String.format(java.util.Locale.ROOT, "%,d", energy(stack))));
        lines.add(Component.translatable("tooltip.nuclearstorage.rod_life", String.format(java.util.Locale.ROOT, "%.1f", life(stack) / 1200.0)));
    }
}
