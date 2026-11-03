package com.deepspacedeployer.client;

import com.deepspacedeployer.power.ElectricEngineBlockEntity;
import com.deepspacedeployer.registry.ModBlocks;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** 物品形态：直接用方块那套 GeckoLib 渲染器画模型。 */
public class ElectricEngineItemRenderer extends BlockEntityWithoutLevelRenderer {

    private static ElectricEngineItemRenderer INSTANCE;
    private ElectricEngineRenderer renderer;
    private ElectricEngineBlockEntity dummy;

    public static ElectricEngineItemRenderer get() {
        if (INSTANCE == null) {
            INSTANCE = new ElectricEngineItemRenderer(Minecraft.getInstance());
        }
        return INSTANCE;
    }

    private ElectricEngineItemRenderer(Minecraft mc) {
        super(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels());
    }

    private ElectricEngineBlockEntity dummy() {
        if (dummy == null) {
            BlockState state = ModBlocks.ELECTRIC_ENGINE.get().defaultBlockState();
            dummy = new ElectricEngineBlockEntity(BlockPos.ZERO, state);
        }
        return dummy;
    }

    private ElectricEngineRenderer renderer() {
        if (renderer == null) {
            renderer = new ElectricEngineRenderer();
        }
        return renderer;
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose,
                             MultiBufferSource buffer, int light, int overlay) {
        renderer().render(dummy(), 0.0F, pose, buffer, light, overlay);
    }
}
