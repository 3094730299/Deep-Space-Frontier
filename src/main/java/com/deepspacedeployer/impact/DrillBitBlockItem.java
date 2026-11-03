package com.deepspacedeployer.impact;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/**
 * A drill bit in item form. Besides being mountable on a motor, this is the item form of
 * the bit block, so the same part can be dropped on the ground and loaded into a Create Big
 * Cannons barrel.
 */
public class DrillBitBlockItem extends BlockItem {

    private final int length;

    public DrillBitBlockItem(Block block, Properties properties, int length) {
        super(block, properties);
        this.length = length;
    }

    /** Reach in blocks, 1 to 3. */
    public int getLength() {
        return length;
    }

    @Override
    public int getDefaultMaxStackSize() {
        return 16;
    }

    /** Bits are parts, not food or fuel; keep the tooltip short. */
    @Override
    public boolean isEnchantable(ItemStack stack) {
        return false;
    }
}
