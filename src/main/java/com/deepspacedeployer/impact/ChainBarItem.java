package com.deepspacedeployer.impact;

import net.minecraft.world.item.BlockItem;

/**
 * The chainsaw bar as an item. It is both a block (so a shaft can drive it) and a part that mounts
 * on a sawmill engine, which is what the engine looks for when one is used on it.
 */
public class ChainBarItem extends BlockItem {

    public ChainBarItem(ChainBarBlock block, Properties properties) {
        super(block, properties);
    }
}
