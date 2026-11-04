package com.deepspacedeployer.impact;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;

/**
 * The neutrino connector: the thing that wires a thruster to a hull core.
 *
 * <p>A neutrino wire is not a cable and does not obey cable rules - there is nothing to run along
 * the hull and nothing to trip over, which is the point of it. Point the connector at a thruster,
 * then at the core, and the two are talking.
 *
 * <p>It has two modes, turned over with the mouse wheel while it is held: wiring, and cutting.
 * Wiring remembers the first end and finishes on the second; cutting takes whatever is pointed at
 * out of the circuit, which on a core means every wire at once.
 */
public class NeutrinoConnectorItem extends Item {

    /** Wiring mode: click one end then the other. */
    public static final int MODE_LINK = 0;
    /** Cutting mode: click anything wired to take it out. */
    public static final int MODE_CUT = 1;
    public static final int MODES = 2;

    public NeutrinoConnectorItem(Properties properties) {
        super(properties);
    }

    /** Which mode the connector is in, wiring by default. */
    public static int mode(ItemStack stack) {
        Integer value = stack.get(ImpactDrillRegistry.NEUTRINO_MODE);
        return value == null ? MODE_LINK : Math.floorMod(value, MODES);
    }

    public static void setMode(ItemStack stack, int mode) {
        stack.set(ImpactDrillRegistry.NEUTRINO_MODE, Math.floorMod(mode, MODES));
    }

    public static Component modeName(int mode) {
        return Component.translatable(mode == MODE_CUT
                ? "deepspacedeployer.connector.mode_cut" : "deepspacedeployer.connector.mode_link");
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
        BlockEntity clicked = level.getBlockEntity(pos);
        boolean core = clicked instanceof HullCoreBlockEntity;
        boolean seat = clicked instanceof ControlSeatBlockEntity;
        boolean thruster = clicked instanceof SmallThrusterBlockEntity;
        if (!core && !thruster && !seat) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }

        if (mode(stack) == MODE_CUT) {
            return cut(level, pos, player, core);
        }

        BlockPos start = stack.get(ImpactDrillRegistry.NEUTRINO_LINK_START);
        if (start == null) {
            stack.set(ImpactDrillRegistry.NEUTRINO_LINK_START, pos);
            player.displayClientMessage(Component.translatable(core
                    ? "deepspacedeployer.connector.core_first"
                    : seat ? "deepspacedeployer.connector.seat_first"
                    : "deepspacedeployer.connector.thruster_first"), true);
            return InteractionResult.SUCCESS;
        }
        if (start.equals(pos)) {
            stack.remove(ImpactDrillRegistry.NEUTRINO_LINK_START);
            player.displayClientMessage(Component.translatable("deepspacedeployer.connector.cancelled"), true);
            return InteractionResult.SUCCESS;
        }

        BlockEntity other = level.getBlockEntity(start);
        boolean otherCore = other instanceof HullCoreBlockEntity;
        boolean otherSeat = other instanceof ControlSeatBlockEntity;
        boolean otherThruster = other instanceof SmallThrusterBlockEntity;
        if (!otherCore && !otherThruster && !otherSeat) {
            // the first end has been broken since it was picked
            stack.remove(ImpactDrillRegistry.NEUTRINO_LINK_START);
            player.displayClientMessage(Component.translatable("deepspacedeployer.connector.gone"), true);
            return InteractionResult.SUCCESS;
        }
        if (otherCore == core) {
            // both ends the same kind: take the new one as the start instead of refusing
            stack.set(ImpactDrillRegistry.NEUTRINO_LINK_START, pos);
            player.displayClientMessage(Component.translatable(core
                    ? "deepspacedeployer.connector.core_first"
                    : seat ? "deepspacedeployer.connector.seat_first"
                    : "deepspacedeployer.connector.thruster_first"), true);
            return InteractionResult.SUCCESS;
        }

        BlockPos corePos = core ? pos : start;
        BlockPos guestPos = core ? start : pos;
        boolean guestSeat = core ? otherSeat : seat;
        if (guestSeat) {
            // a chair is wired the other way round from a thruster: the chair remembers the console,
            // because it is the chair that will be asked where its orders go
            if (!ControlSeatBlockEntity.wire(level, corePos, guestPos, player)) {
                return InteractionResult.SUCCESS;
            }
        } else if (!HullCoreBlockEntity.link(level, corePos, guestPos, player)) {
            // link() has already said why: too far, already wired, or not the same ship
            return InteractionResult.SUCCESS;
        }
        stack.remove(ImpactDrillRegistry.NEUTRINO_LINK_START);
        player.displayClientMessage(Component.translatable("deepspacedeployer.connector.wired"), true);
        return InteractionResult.SUCCESS;
    }

    /** Takes whatever was clicked out of the circuit. */
    private InteractionResult cut(Level level, BlockPos pos, Player player, boolean core) {
        if (core && level.getBlockEntity(pos) instanceof HullCoreBlockEntity hull) {
            int before = hull.thrusters().size();
            hull.unlinkAll();
            player.displayClientMessage(Component.translatable(
                    before == 0 ? "deepspacedeployer.connector.nothing_wired" : "deepspacedeployer.connector.cut_all",
                    before), true);
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof ControlSeatBlockEntity seat) {
            if (seat.core() == null) {
                player.displayClientMessage(Component.translatable("deepspacedeployer.connector.nothing_wired"), true);
            } else {
                seat.setCore(null);
                player.displayClientMessage(Component.translatable("deepspacedeployer.connector.cut_seat"), true);
            }
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof SmallThrusterBlockEntity thruster) {
            BlockPos commander = thruster.commander();
            if (commander == null || !(level.getBlockEntity(commander) instanceof HullCoreBlockEntity hull)
                    || !hull.unlink(pos)) {
                player.displayClientMessage(Component.translatable("deepspacedeployer.connector.nothing_wired"), true);
            } else {
                player.displayClientMessage(Component.translatable("deepspacedeployer.connector.cut_one"), true);
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip,
                                TooltipFlag flag) {
        int mode = mode(stack);
        tooltip.add(Component.translatable("deepspacedeployer.connector.mode",
                modeName(mode).copy().withStyle(mode == MODE_CUT ? ChatFormatting.RED : ChatFormatting.AQUA)));
        tooltip.add(Component.translatable("deepspacedeployer.connector.cycle").withStyle(ChatFormatting.DARK_GRAY));
        if (mode == MODE_LINK && stack.has(ImpactDrillRegistry.NEUTRINO_LINK_START)) {
            tooltip.add(Component.translatable("deepspacedeployer.connector.pending").withStyle(ChatFormatting.GOLD));
        }
    }
}
