package com.deepspacedeployer.item;

import net.minecraft.world.item.BlockItem;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

import java.util.function.Consumer;

/**
 * 基础蓄电池的方块物品：物品栏/手上/掉落物都用 3D 模型渲染（和发动机同一套逻辑）。
 *
 * <p>物品模型写 {@code builtin/entity}，由
 * {@link com.deepspacedeployer.client.BasicBatteryItemRenderer} 用 GeckoLib 画，
 * 和放下的方块是同一个模型，不再用 2D 贴图。</p>
 */
public class BasicBatteryItem extends BlockItem {

    public BasicBatteryItem(net.minecraft.world.level.block.Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            @Override
            public net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return com.deepspacedeployer.client.BasicBatteryItemRenderer.get();
            }
        });
    }
}
