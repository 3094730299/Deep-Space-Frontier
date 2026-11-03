package com.deepspacedeployer.impact;

import net.minecraft.world.item.Item;

/**
 * A saw blade as a part: right-click a sawmill engine with one to mount it, empty hand to
 * take it off. The size decides how wide a disc the blade is, and therefore how much it
 * cuts in one pass.
 */
public class SawBladeItem extends Item {

    private final int size;

    public SawBladeItem(Properties properties, int size) {
        super(properties);
        this.size = size;
    }

    /** Blade size in blocks across, 1 to 3. */
    public int getSize() {
        return size;
    }
}
