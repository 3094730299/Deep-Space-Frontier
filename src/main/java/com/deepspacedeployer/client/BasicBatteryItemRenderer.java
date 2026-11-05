package com.deepspacedeployer.client;

import com.deepspacedeployer.power.BasicBatteryBlockEntity;
import com.deepspacedeployer.registry.ModBlocks;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** 蓄电池物品形态：直接用方块那套 GeckoLib 渲染器画模型（同发动机）。 */
public class BasicBatteryItemRenderer extends BlockEntityWithoutLevelRenderer {

    private static BasicBatteryItemRenderer INSTANCE;
    private BasicBatteryRenderer renderer;
    private BasicBatteryBlockEntity dummy;

    public static BasicBatteryItemRenderer get() {
        if (INSTANCE == null) {
            INSTANCE = new BasicBatteryItemRenderer(Minecraft.getInstance());
        }
        return INSTANCE;
    }

    private BasicBatteryItemRenderer(Minecraft mc) {
        super(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels());
    }

    private BasicBatteryBlockEntity dummy() {
        if (dummy == null) {
            BlockState state = ModBlocks.BASIC_BATTERY.get().defaultBlockState();
            dummy = new BasicBatteryBlockEntity(BlockPos.ZERO, state);
        }
        return dummy;
    }

    private BasicBatteryRenderer renderer() {
        if (renderer == null) {
            renderer = new BasicBatteryRenderer();
        }
        return renderer;
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose,
                             MultiBufferSource buffer, int light, int overlay) {
        renderer().render(dummy(), 0.0F, pose, buffer, light, overlay);
    }
}
