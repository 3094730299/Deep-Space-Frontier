package com.deepspacedeployer.client;

import com.deepspacedeployer.blockentity.OilTankBlockEntity;
import com.deepspacedeployer.registry.ModBlocks;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** 物品形态的渲染：用和方块同一个 GeckoLib 渲染器画模型。 */
public class OilTankItemRenderer extends BlockEntityWithoutLevelRenderer {

    private static OilTankItemRenderer INSTANCE;
    private OilTankRenderer renderer;
    private OilTankBlockEntity dummy;

    public static OilTankItemRenderer get() {
        if (INSTANCE == null) {
            Minecraft mc = Minecraft.getInstance();
            INSTANCE = new OilTankItemRenderer(mc);
        }
        return INSTANCE;
    }

    private OilTankItemRenderer(Minecraft mc) {
        super(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels());
    }

    private OilTankBlockEntity dummy() {
        if (dummy == null) {
            BlockState state = ModBlocks.OIL_TANK.get().defaultBlockState();
            dummy = new OilTankBlockEntity(BlockPos.ZERO, state);
        }
        return dummy;
    }

    private OilTankRenderer renderer() {
        if (renderer == null) {
            renderer = new OilTankRenderer();
        }
        return renderer;
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose,
                             MultiBufferSource buffer, int light, int overlay) {
        renderer().render(dummy(), 0.0F, pose, buffer, light, overlay);
    }
}
