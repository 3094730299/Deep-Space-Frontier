package com.deepspacedeployer.client;

import com.deepspacedeployer.item.GeneratorItem;
import com.deepspacedeployer.power.GeneratorBlockEntity;
import com.deepspacedeployer.registry.ModBlocks;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 发电机物品形态：直接用方块那套 GeckoLib 渲染器画。
 *
 * <p><b>NBT 决定显不显示铜线圈</b>（老板 2026-11-06 定的方案）：物品上有
 * {@code generator_coil} 组件时，把假方块实体的线圈状态设成 true，
 * 静止动画就会选「已装」（{@code 传动杆} 缩放在 1）而不是「未装」（缩放 0）。
 * 于是物品栏里能<b>同时看到线圈 + 框架</b>，不用做两套 item 模型。</p>
 */
public class GeneratorItemRenderer extends BlockEntityWithoutLevelRenderer {

    private static GeneratorItemRenderer INSTANCE;
    private GeneratorRenderer renderer;
    private GeneratorBlockEntity dummy;

    public static GeneratorItemRenderer get() {
        if (INSTANCE == null) {
            INSTANCE = new GeneratorItemRenderer(Minecraft.getInstance());
        }
        return INSTANCE;
    }

    private GeneratorItemRenderer(Minecraft mc) {
        super(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels());
    }

    private GeneratorBlockEntity dummy() {
        if (dummy == null) {
            BlockState state = ModBlocks.GENERATOR.get().defaultBlockState();
            dummy = new GeneratorBlockEntity(BlockPos.ZERO, state);
        }
        return dummy;
    }

    private GeneratorRenderer renderer() {
        if (renderer == null) {
            renderer = new GeneratorRenderer();
        }
        return renderer;
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose,
                             MultiBufferSource buffer, int light, int overlay) {
        GeneratorBlockEntity blockEntity = dummy();
        boolean coil = GeneratorItem.hasCoil(stack);
        if (blockEntity.isCoilInstalled() != coil) {
            blockEntity.setCoilInstalled(coil);      // 没有 level，不会碰服务端那一套
        }
        renderer().render(blockEntity, 0.0F, pose, buffer, light, overlay);
    }
}
