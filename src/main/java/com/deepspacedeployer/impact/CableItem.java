package com.deepspacedeployer.impact;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * The cable itself. Right-click one connector to remember it, right-click a second one to run the
 * cable between them - the same two-step the rope in Simulated uses.
 */
public class CableItem extends Item {

    public CableItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();
        if (player == null || !(level.getBlockEntity(pos) instanceof CableConnectorBlockEntity connector)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        BlockPos start = stack.get(ImpactDrillRegistry.CABLE_LINK_START);
        if (start == null) {
            stack.set(ImpactDrillRegistry.CABLE_LINK_START, pos);
            player.displayClientMessage(Component.translatable("deepspacedeployer.cable.first_end"), true);
            return InteractionResult.SUCCESS;
        }
        if (start.equals(pos)) {
            stack.remove(ImpactDrillRegistry.CABLE_LINK_START);
            player.displayClientMessage(Component.translatable("deepspacedeployer.cable.cancelled"), true);
            return InteractionResult.SUCCESS;
        }
        if (connector.hasPartner()) {
            player.displayClientMessage(Component.translatable("deepspacedeployer.cable.busy"), true);
            return InteractionResult.SUCCESS;
        }
        if (!CableConnectorBlockEntity.link(level, start, pos, player)) {
            player.displayClientMessage(Component.translatable("deepspacedeployer.cable.failed"), true);
            return InteractionResult.SUCCESS;
        }
        stack.remove(ImpactDrillRegistry.CABLE_LINK_START);
        if (!player.hasInfiniteMaterials()) {
            stack.shrink(1);
        }
        player.displayClientMessage(Component.translatable("deepspacedeployer.cable.connected"), true);
        return InteractionResult.SUCCESS;
    }
}
