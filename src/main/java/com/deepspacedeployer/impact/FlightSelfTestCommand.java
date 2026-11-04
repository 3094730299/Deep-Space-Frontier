package com.deepspacedeployer.impact;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * The command that runs the flight self test: {@code /impactdrill selftest}.
 *
 * <p>It exists because "the flight control does not work" is not a report anybody can act on. The
 * core kicks its own hull, watches what the law does about it, and prints one line per channel -
 * whether the spin died, whether the attitude came back and stayed, and whether the ship sat on its
 * point - each with the number it measured and the number it wanted. That is the difference between
 * a captain saying the ship feels wrong and a captain saying the attitude settles half a degree out
 * after three seconds, and only one of those can be fixed without a guess.
 *
 * <p>Which core is tested: the one being looked at, then the one the player is sitting at, then
 * whichever is nearest. A captain standing on the deck looking at the console means the console.
 */
@EventBusSubscriber(modid = ImpactDrillModule.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class FlightSelfTestCommand {

    /** How far away a core may be and still be found without looking at it, in blocks. */
    private static final double NEARBY = 24.0;

    private FlightSelfTestCommand() {
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("impactdrill")
                .then(Commands.literal("selftest")
                        .executes(context -> run(context.getSource()))));
    }

    private static int run(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.translatable("deepspacedeployer.selftest.player_only"));
            return 0;
        }
        HullCoreBlockEntity core = find(player);
        if (core == null) {
            source.sendFailure(Component.translatable("deepspacedeployer.selftest.no_core"));
            return 0;
        }
        if (!core.isEnabled()) {
            // a core that is not armed asks nothing of its hull, so the test would report the ship
            // doing exactly what an unarmed ship does: nothing
            source.sendFailure(Component.translatable("deepspacedeployer.selftest.not_armed"));
            return 0;
        }
        core.askForSelfTest();
        source.sendSuccess(() -> Component.translatable("deepspacedeployer.selftest.starting",
                core.getBlockPos().toShortString()), false);
        return 1;
    }

    /** The core being looked at, else the one being sat at, else the nearest one in range. */
    private static HullCoreBlockEntity find(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 reach = player.getLookAngle().scale(24.0);
        BlockHitResult hit = player.level().clip(new ClipContext(eye, eye.add(reach),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.BLOCK
                && player.level().getBlockEntity(hit.getBlockPos()) instanceof HullCoreBlockEntity looked) {
            return looked;
        }
        Entity riding = player.getVehicle();
        if (riding instanceof ControlSeatEntity seat
                && player.level().getBlockEntity(seat.seat()) instanceof ControlSeatBlockEntity chair
                && chair.core() != null
                && player.level().getBlockEntity(chair.core()) instanceof HullCoreBlockEntity sat) {
            return sat;
        }
        HullCoreBlockEntity nearest = null;
        double best = NEARBY * NEARBY;
        int span = (int) Math.ceil(NEARBY);
        for (int x = -span; x <= span; x++) {
            for (int y = -span; y <= span; y++) {
                for (int z = -span; z <= span; z++) {
                    net.minecraft.core.BlockPos at = player.blockPosition().offset(x, y, z);
                    if (!(player.level().getBlockEntity(at) instanceof HullCoreBlockEntity core)) {
                        continue;
                    }
                    double away = player.position().distanceToSqr(Vec3.atCenterOf(at));
                    if (away < best) {
                        best = away;
                        nearest = core;
                    }
                }
            }
        }
        return nearest;
    }
}
