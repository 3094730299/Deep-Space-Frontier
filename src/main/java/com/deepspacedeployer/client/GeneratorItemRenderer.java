package com.deepspacedeployer.client;

import com.deepspacedeployer.item.GeneratorItem;
import com.deepspacedeployer.power.GeneratorBlock;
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

import java.util.HashMap;
import java.util.Map;

/**
 * 发电机物品形态：直接用方块那套 GeckoLib 渲染器画。
 *
 * <p><b>NBT 决定显不显示铜线圈</b>（老板 2026-11-06 定的方案）：物品上有
 * {@code generator_coil} 组件时用一台 {@code coil=true} 的假方块实体，否则用 {@code coil=false} 的 ——
 * 静止动画就会选「已装」（{@code 传动杆} 缩放在 1）还是「未装」（缩放 0）。
 * 于是物品栏里能<b>同时看到线圈 + 框架</b>，不用做两套 item 模型。</p>
 *
 * <p>⚠️ 线圈状态现在在<b>方块状态</b>里，所以假方块实体必须<b>用对应状态造出来</b>；
 * 造完再 {@code setCoilInstalled()} 是不行的（那需要 level，物品栏里没有）。</p>
 */
public class GeneratorItemRenderer extends BlockEntityWithoutLevelRenderer {

    private static GeneratorItemRenderer INSTANCE;
    private GeneratorRenderer renderer;
    private final Map<Boolean, GeneratorBlockEntity> dummies = new HashMap<>();

    public static GeneratorItemRenderer get() {
        if (INSTANCE == null) {
            INSTANCE = new GeneratorItemRenderer(Minecraft.getInstance());
        }
        return INSTANCE;
    }

    private GeneratorItemRenderer(Minecraft mc) {
        super(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels());
    }

    private GeneratorBlockEntity dummy(boolean coil) {
        return dummies.computeIfAbsent(coil, key -> {
            BlockState state = ModBlocks.GENERATOR.get().defaultBlockState()
                    .setValue(GeneratorBlock.COIL, key);
            return new GeneratorBlockEntity(BlockPos.ZERO, state);
        });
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
        GeneratorBlockEntity blockEntity = dummy(GeneratorItem.hasCoil(stack));
        renderer().render(blockEntity, 0.0F, pose, buffer, light, overlay);
    }
}
