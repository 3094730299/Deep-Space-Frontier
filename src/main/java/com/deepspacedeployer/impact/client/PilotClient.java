package com.deepspacedeployer.impact.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.deepspacedeployer.impact.ControlSeatBlockEntity;
import com.deepspacedeployer.impact.ControlSeatEntity;
import com.deepspacedeployer.impact.ImpactDrillModule;
import com.deepspacedeployer.impact.PilotPayloads;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The pilot's hands: the keyboard, the mouse, and the chair that decides which of them the ship is
 * listening to.
 *
 * <p>Two ways to be at the controls. One is to stand at a hull core that has taken this player on,
 * which is how the star-ship mode is flown: the moving about with the game's own movement keys, the
 * rotation with the arrow keys, Q and E for roll. The other is to sit in a control seat and press the
 * take-control key, which is a pilot's chair: forward and back, left and right are turns, and the nose
 * follows the view - swing the mouse and the ship comes round after it, let go and it stays where it
 * was left.
 *
 * <p>The nose-following is done from how far the view moved since the last tick, not from where it is
 * pointing. Pointing at it would be a chase: the pilot is sitting on the ship, so the ship turning
 * turns the view as well, and a law that chased the view would chase its own tail. A rate does not.
 */
@EventBusSubscriber(modid = ImpactDrillModule.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class PilotClient {

    public static final String CATEGORY = "key.categories.deepspacedeployer";

    private static final KeyMapping PITCH_UP = new KeyMapping("key.impact_drill.pilot_pitch_up",
            InputConstants.Type.KEYSYM, InputConstants.KEY_UP, CATEGORY);
    private static final KeyMapping PITCH_DOWN = new KeyMapping("key.impact_drill.pilot_pitch_down",
            InputConstants.Type.KEYSYM, InputConstants.KEY_DOWN, CATEGORY);
    private static final KeyMapping YAW_LEFT = new KeyMapping("key.impact_drill.pilot_yaw_left",
            InputConstants.Type.KEYSYM, InputConstants.KEY_LEFT, CATEGORY);
    private static final KeyMapping YAW_RIGHT = new KeyMapping("key.impact_drill.pilot_yaw_right",
            InputConstants.Type.KEYSYM, InputConstants.KEY_RIGHT, CATEGORY);
    private static final KeyMapping ROLL_LEFT = new KeyMapping("key.impact_drill.pilot_roll_left",
            InputConstants.Type.KEYSYM, InputConstants.KEY_Q, CATEGORY);
    private static final KeyMapping ROLL_RIGHT = new KeyMapping("key.impact_drill.pilot_roll_right",
            InputConstants.Type.KEYSYM, InputConstants.KEY_E, CATEGORY);
    private static final KeyMapping AUTO_LEVEL = new KeyMapping("key.impact_drill.pilot_auto_level",
            InputConstants.Type.KEYSYM, InputConstants.KEY_H, CATEGORY);
    /** The key a pilot in a chair presses to take the controls, and again to give them back. */
    private static final KeyMapping TAKE_CONTROL = new KeyMapping("key.impact_drill.take_control",
            InputConstants.Type.KEYSYM, InputConstants.KEY_LALT, CATEGORY);

    /** How much view movement counts as a full deflection of the stick, in degrees per tick. */
    private static final double VIEW_YAW_RATE = 1.0 / 12.0;
    private static final double VIEW_PITCH_RATE = 1.0 / 12.0;
    /** View movement below this is the mouse breathing, not the pilot asking for anything. */
    private static final double VIEW_DEADZONE = 0.15;

    /** The core this player is at the controls of, or null. */
    private static BlockPos flying;
    /** Whether a pilot in a chair has taken the controls. */
    private static boolean seated;
    /** Ticks since anything was held, so the last order of a stick being let go is still sent. */
    private static int quiet;
    private static float lastYaw;
    private static float lastPitch;

    private PilotClient() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        PilotPayloads.takenHook = payload -> {
            flying = payload.flying() ? payload.pos() : null;
            quiet = 0;
        };
    }

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(PITCH_UP);
        event.register(PITCH_DOWN);
        event.register(YAW_LEFT);
        event.register(YAW_RIGHT);
        event.register(ROLL_LEFT);
        event.register(ROLL_RIGHT);
        event.register(AUTO_LEVEL);
        event.register(TAKE_CONTROL);
    }

    /** True while this player is sitting in a chair with the controls taken. */
    private static boolean atTheControls() {
        Minecraft minecraft = Minecraft.getInstance();
        return seated && minecraft.screen == null && minecraft.player != null
                && minecraft.player.getVehicle() instanceof ControlSeatEntity;
    }

    /**
     * While a pilot in a chair has the controls, the rest of the keyboard is out of the way.
     *
     * <p>The presses are eaten before the player is ticked, which is when the game looks at its own
     * keys - so a press eaten here is a press that never happened: no inventory, no dropped item, no
     * swapped hand, no hotbar, and no sneak that would stand the pilot up out of the chair in mid-air.
     * Escape is not among them, because a pilot must always be able to get out of the game.
     *
     * <p>The keys the ship does use are read straight off the keyboard instead, since the game's own
     * key state is exactly what is being eaten here.
     */
    @EventBusSubscriber(modid = ImpactDrillModule.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class Keys {

        private Keys() {
        }

        @SubscribeEvent
        public static void onTick(ClientTickEvent.Pre event) {
            if (!atTheControls()) {
                return;
            }
            Options options = Minecraft.getInstance().options;
            options.keyInventory.consumeClick();
            options.keyDrop.consumeClick();
            options.keySwapOffhand.consumeClick();
            options.keyShift.consumeClick();
            options.keyJump.consumeClick();
            options.keySprint.consumeClick();
            options.keyPlayerList.consumeClick();
            options.keyTogglePerspective.consumeClick();
            options.keyChat.consumeClick();
            options.keyCommand.consumeClick();
            for (KeyMapping slot : options.keyHotbarSlots) {
                slot.consumeClick();
            }
        }

        @SubscribeEvent
        public static void onMouse(InputEvent.MouseButton.Pre event) {
            if (atTheControls()) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void onScroll(InputEvent.MouseScrollingEvent event) {
            if (atTheControls()) {
                event.setCanceled(true);
            }
        }
    }

    /** Once a tick, on the client: what the pilot's hands are doing, sent to whoever owns the stick. */
    @EventBusSubscriber(modid = ImpactDrillModule.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class Ticker {

        private Ticker() {
        }

        @SubscribeEvent
        public static void onTick(ClientTickEvent.Post event) {
            Minecraft minecraft = Minecraft.getInstance();
            LocalPlayer player = minecraft.player;
            if (player == null) {
                return;
            }
            if (TAKE_CONTROL.consumeClick() && player.getVehicle() instanceof ControlSeatEntity) {
                seated = !seated;
                quiet = 0;
                player.displayClientMessage(Component.translatable(
                        seated ? "deepspacedeployer.seat.taken" : "deepspacedeployer.seat.released",
                        TAKE_CONTROL.getTranslatedKeyMessage()), true);
            }
            BlockPos target = target(player);
            if (target == null) {
                seated = false;
                flying = null;
                return;
            }
            if (minecraft.screen != null) {
                stop(target);
                return;
            }
            Input input = player.input;
            boolean inChair = atTheControls();
            boolean ahead = inChair ? down(minecraft, minecraft.options.keyUp) : input.up;
            boolean astern = inChair ? down(minecraft, minecraft.options.keyDown) : input.down;
            boolean climb = inChair ? down(minecraft, minecraft.options.keyJump) : input.jumping;
            boolean sink = inChair ? down(minecraft, minecraft.options.keyShift) : input.shiftKeyDown;
            float forward = (ahead ? 1.0f : 0.0f) - (astern ? 1.0f : 0.0f);
            float upward = (climb ? 1.0f : 0.0f) - (sink ? 1.0f : 0.0f);
            float roll = (ROLL_LEFT.isDown() ? 1.0f : 0.0f) - (ROLL_RIGHT.isDown() ? 1.0f : 0.0f);
            float sideways = 0.0f;
            float yaw;
            float pitch;
            if (inChair) {
                // the chair: left and right are turns, and the nose follows the view
                yaw = (down(minecraft, minecraft.options.keyLeft) ? 1.0f : 0.0f)
                        - (down(minecraft, minecraft.options.keyRight) ? 1.0f : 0.0f) + viewYaw(player);
                pitch = viewPitch(player);
            } else {
                sideways = (input.right ? 1.0f : 0.0f) - (input.left ? 1.0f : 0.0f);
                yaw = (YAW_LEFT.isDown() ? 1.0f : 0.0f) - (YAW_RIGHT.isDown() ? 1.0f : 0.0f);
                pitch = (PITCH_UP.isDown() ? 1.0f : 0.0f) - (PITCH_DOWN.isDown() ? 1.0f : 0.0f);
            }
            yaw = Mth.clamp(yaw, -1.0f, 1.0f);
            pitch = Mth.clamp(pitch, -1.0f, 1.0f);
            boolean held = forward != 0.0f || sideways != 0.0f || upward != 0.0f
                    || pitch != 0.0f || yaw != 0.0f || roll != 0.0f || AUTO_LEVEL.isDown();
            quiet = held ? 0 : quiet + 1;
            if (quiet > 1) {
                return;
            }
            PacketDistributor.sendToServer(new PilotPayloads.Order(target, forward, sideways, upward,
                    pitch, yaw, roll, AUTO_LEVEL.isDown()));
        }

        /** Whether the key the player has bound to this is being held, whatever the game thinks. */
        private static boolean down(Minecraft minecraft, KeyMapping mapping) {
            return InputConstants.isKeyDown(minecraft.getWindow().getWindow(), mapping.getKey().getValue());
        }

        /**
         * Which console this player's hands are on, or null for nobody's.
         *
         * <p>Two things and no more: sitting in a chair that is wired to a console, and having taken
         * the controls with the key. The console does tell a client when it has taken a pilot on - but
         * being within reach of a console is not flying, and a hull that answers the keys of whoever
         * happens to be standing near it is a hull that flies itself into the ground the moment its
         * captain walks past with a hand on the movement keys.
         */
        private static BlockPos target(LocalPlayer player) {
            if (!atTheControls()) {
                return null;
            }
            if (player.getVehicle() instanceof ControlSeatEntity chair
                    && player.level().getBlockEntity(chair.seat()) instanceof ControlSeatBlockEntity seat) {
                return seat.core();
            }
            return null;
        }

        /** How far the view has swung since the last tick, as a stick order. */
        private static float viewYaw(LocalPlayer player) {
            float moved = Mth.wrapDegrees(player.getYRot() - lastYaw);
            lastYaw = player.getYRot();
            return (float) (Math.abs(moved) < VIEW_DEADZONE ? 0.0 : moved * VIEW_YAW_RATE);
        }

        private static float viewPitch(LocalPlayer player) {
            float moved = player.getXRot() - lastPitch;
            lastPitch = player.getXRot();
            // looking down is the nose going down, and the screen's y grows downwards
            return (float) (Math.abs(moved) < VIEW_DEADZONE ? 0.0 : moved * VIEW_PITCH_RATE);
        }

        /**
         * Tells the console the stick has been let go of, which it would work out on its own a moment
         * later - but a hull that keeps turning while its pilot is in a menu reads as a stuck key.
         */
        private static void stop(BlockPos target) {
            if (quiet > 1) {
                return;
            }
            quiet = 2;
            PacketDistributor.sendToServer(new PilotPayloads.Order(target, 0.0f, 0.0f, 0.0f,
                    0.0f, 0.0f, 0.0f, false));
        }
    }
}
