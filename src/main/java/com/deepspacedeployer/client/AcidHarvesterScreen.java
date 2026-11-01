package com.deepspacedeployer.client;

import com.deepspacedeployer.DeepSpaceDeployer;
import com.deepspacedeployer.harvester.AcidHarvesterMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/** 采集器界面（简易版：画一个深色底 + 槽位框）。 */
public class AcidHarvesterScreen extends AbstractContainerScreen<AcidHarvesterMenu> {

    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "textures/gui/acid_harvester.png");

    public AcidHarvesterScreen(AcidHarvesterMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = 166;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.blit(BG, leftPos, topPos, 0, 0, imageWidth, imageHeight);
    }
}
