package com.deepspacedeployer.item;

import net.minecraft.world.item.BlockItem;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

import java.util.function.Consumer;

/**
 * 基础电力发动机的方块物品：物品栏/手上/掉落物都用 3D 模型渲染。
 *
 * <p>物品模型写 {@code builtin/entity}，由
 * {@link com.deepspacedeployer.client.ElectricEngineItemRenderer} 用 GeckoLib 画，
 * 和放下的方块是同一个模型。</p>
 */
public class ElectricEngineItem extends BlockItem {

    public ElectricEngineItem(net.minecraft.world.level.block.Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            @Override
            public net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return com.deepspacedeployer.client.ElectricEngineItemRenderer.get();
            }
        });
    }
}
