package com.deepspacedeployer.impact;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

import java.util.List;

/**
 * A block item that says what the block is for.
 *
 * <p>Neither of the flight blocks is guessable from its name, and neither can show its own rules:
 * which way a nozzle pushes, and that a console does nothing at all until a thruster is wired to it,
 * are things only a line of text can say. So the line goes on the item, where it is read once and
 * remembered.
 */
public class HintBlockItem extends BlockItem {

    private final String[] hints;

    public HintBlockItem(Block block, Properties properties, String... hints) {
        super(block, properties);
        this.hints = hints;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip,
                               TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        for (String hint : hints) {
            tooltip.add(Component.translatable(hint).withStyle(ChatFormatting.GRAY));
        }
    }
}
