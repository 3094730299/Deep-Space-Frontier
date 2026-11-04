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
 * The wire that ties an aerial to a set. Right-click the radio first, then the foot of the mast:
 * the same two-step the cable item uses. Sneak-right-clicking a radio cuts all of its aerials off.
 */
public class RadioWireItem extends Item {

    public RadioWireItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();
        if (player == null) {
            return InteractionResult.PASS;
        }
        boolean antenna = level.getBlockState(pos).getBlock() instanceof AntennaBlock;
        boolean radio = level.getBlockEntity(pos) instanceof RadioBlockEntity;
        if (!antenna && !radio) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (radio && player.isShiftKeyDown()) {
            if (level.getBlockEntity(pos) instanceof RadioBlockEntity station) {
                station.clearAntennas();
                player.displayClientMessage(Component.translatable("deepspacedeployer.radio.aerials_cleared"), true);
            }
            stack.remove(ImpactDrillRegistry.CABLE_LINK_START);
            return InteractionResult.SUCCESS;
        }
        if (radio) {
            stack.set(ImpactDrillRegistry.CABLE_LINK_START, pos);
            player.displayClientMessage(Component.translatable("deepspacedeployer.radio.wire_from"), true);
            return InteractionResult.SUCCESS;
        }
        // an aerial: the first click has to have been on a radio
        BlockPos start = stack.get(ImpactDrillRegistry.CABLE_LINK_START);
        if (start == null || !(level.getBlockEntity(start) instanceof RadioBlockEntity station)) {
            player.displayClientMessage(Component.translatable("deepspacedeployer.radio.wire_first"), true);
            return InteractionResult.SUCCESS;
        }
        if (!station.addAntenna(pos)) {
            player.displayClientMessage(Component.translatable("deepspacedeployer.radio.wire_failed"), true);
            return InteractionResult.SUCCESS;
        }
        stack.remove(ImpactDrillRegistry.CABLE_LINK_START);
        if (!player.hasInfiniteMaterials()) {
            stack.shrink(1);
        }
        player.displayClientMessage(Component.translatable("deepspacedeployer.radio.wire_done",
                RadioBlockEntity.reach(station)), true);
        return InteractionResult.SUCCESS;
    }
}
