package com.deepspacedeployer.client;

import com.deepspacedeployer.DeepSpaceDeployer;
import com.deepspacedeployer.blockentity.OilTankBlockEntity;
import com.deepspacedeployer.blockentity.OilTankNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 看向小型油仓时在屏幕角落显示「总量 / 总容量」。
 *
 * <p>不依赖 Create：自己画 HUD，装不装机械动力都能用。
 * 需要机械动力护目镜那种体验的玩家，看到的信息是一致的。</p>
 */
@EventBusSubscriber(modid = DeepSpaceDeployer.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class OilTankHud {

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui) {
            return;
        }
        if (!(mc.hitResult instanceof BlockHitResult hit)) {
            return;
        }
        if (!(mc.level.getBlockEntity(hit.getBlockPos()) instanceof OilTankBlockEntity tank)) {
            return;
        }

        OilTankNetwork net = tank.network();
        int amount = net.getTotalAmount();
        int capacity = net.getTotalCapacity();
        FluidStack fluid = net.getFluid();

        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal("小型油仓").withStyle(ChatFormatting.GOLD));
        lines.add(Component.literal("连接仓数: " + net.tanks().size() + " / " + OilTankNetwork.MAX_TANKS)
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("容量: " + amount + " / " + capacity + " mB")
                .withStyle(ChatFormatting.AQUA));
        if (!fluid.isEmpty()) {
            lines.add(Component.literal("流体: " + fluid.getHoverName().getString())
                    .withStyle(ChatFormatting.WHITE));
        } else {
            lines.add(Component.literal("流体: 空").withStyle(ChatFormatting.DARK_GRAY));
        }

        GuiGraphics graphics = event.getGuiGraphics();
        int x = 8;
        int y = graphics.guiHeight() / 2 + 40;
        for (Component line : lines) {
            graphics.drawString(mc.font, line, x, y, 0xFFFFFF, true);
            y += 10;
        }
    }

    private OilTankHud() {
    }
}
