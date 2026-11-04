package com.deepspacedeployer.impact;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.function.Consumer;

/**
 * The multi-tool: what a captain adjusts a hull core with.
 *
 * <p>Sneak and right-click a core and it opens the flight control's settings - the knobs the law
 * leaves to the ship rather than to the designer, and the modules folded in beside them: the attitude
 * stabiliser and whatever else the pack's other flight controller builds as blocks of its own. They
 * are on a tool rather than on the console because they are the sort of thing that is set once for a
 * ship and then never thought about again, and an item that lives in a pocket is how a setting gets
 * carried from one ship to the next.
 *
 * <p>Not sneaking, it does nothing to a core at all: the core's own right-click is arming it and
 * cycling what it is to hold, and a tool that ate that interaction would be a tool that stops a
 * captain from flying.
 */
public class MultiToolItem extends Item {

    /**
     * Opening the settings, put in by the client setup.
     *
     * <p>The screen is a client class and this one is loaded by both sides, including the dedicated
     * server, so the two are kept apart by this hook rather than by a class reference: the server
     * simply never fills it in, and the empty default is what a server would do with a screen anyway.
     */
    public static Consumer<HullCoreBlockEntity> opener = core -> {
    };

    public MultiToolItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        if (context.getPlayer() == null || !context.getPlayer().isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        /*
         * The console is three cells with the block entity in the middle one, so a captain aiming at
         * either end of the desk is aiming at a cell that has no entity in it. The cell is turned into
         * the middle one first - the same conversion the core makes everywhere else - so the ends of
         * the desk are as good a place to point the tool as the middle is.
         */
        BlockPos clicked = context.getClickedPos();
        BlockState state = level.getBlockState(clicked);
        BlockPos main = state.getBlock() instanceof HullCoreBlock
                ? HullCoreBlock.mainOf(state, clicked)
                : clicked;
        if (!(level.getBlockEntity(main) instanceof HullCoreBlockEntity core)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            opener.accept(core);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip,
                               TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable("deepspacedeployer.hint.multi_tool").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("deepspacedeployer.hint.multi_tool_2").withStyle(ChatFormatting.DARK_GRAY));
    }
}
