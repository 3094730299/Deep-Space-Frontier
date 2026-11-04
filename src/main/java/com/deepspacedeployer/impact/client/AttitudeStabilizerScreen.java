package com.deepspacedeployer.impact.client;

import com.deepspacedeployer.impact.FlightControl;
import com.deepspacedeployer.impact.HullCoreBlockEntity;
import com.deepspacedeployer.impact.PilotPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The attitude stabiliser, on a page of its own.
 *
 * <p>Reached from the stabiliser's row on the core's screen and left the same way, so that the core's
 * screen stays the length it is while modules keep arriving. Everything on it is one of the indexed
 * knobs the core already knows how to set, read back off the core every frame and asked for by
 * message - the same bargain the core's own screen makes, for the same reason: what shows is what the
 * ship is flying with, and the core has the last word on every number.
 *
 * <p>What is on it is the module as the pack's other flight controller builds it - a mode and two
 * gains - and its presets are the pack's idea too: three settings to try before dialling numbers, with
 * the weakest of them the one this core is built with.
 */
public class AttitudeStabilizerScreen extends Screen {

    /** The core being adjusted, held by reference so a block that is broken cannot be dialled. */
    private final HullCoreBlockEntity core;
    private Button mode;
    private final Button[] down = new Button[2];
    private final Button[] up = new Button[2];
    private Button back;

    /**
     * The presets, weakest first: gain, then damping.
     *
     * <p>The pack's own are five and one, fifty and ten, five hundred and fifty. The top of that range
     * is a hull the size of a house being thrown around by a wheel the size of a car; on the hulls this
     * drill is bolted to, the strong one is fifty. The envelope limiter is what keeps even that from
     * being violent - a gain above what the thrusters can deliver is spent against the limiter and not
     * against the ship.
     */
    private static final double[][] PRESETS = {
            {FlightControl.DEFAULT_ATTITUDE_KP, FlightControl.DEFAULT_ATTITUDE_KD},
            {20.0, 5.0},
            {FlightControl.MOST_ATTITUDE_GAIN, 15.0},
    };

    /** Spelled out whole, so that a checker can hold the keys against the language files. */
    private static String presetKey(int which) {
        return switch (which) {
            case 0 -> "deepspacedeployer.tune.preset_weak";
            case 1 -> "deepspacedeployer.tune.preset_medium";
            default -> "deepspacedeployer.tune.preset_strong";
        };
    }

    private static final int ROW_HEIGHT = 22;
    private static final int BUTTON_WIDTH = 20;
    private static final int VALUE_WIDTH = 64;
    private static final int MODE_WIDTH = 120;

    public AttitudeStabilizerScreen(HullCoreBlockEntity core) {
        super(Component.translatable("deepspacedeployer.tune.stabilizer"));
        this.core = core;
    }

    /** Opens the stabiliser's page for a core, on the client. */
    public static void open(HullCoreBlockEntity core) {
        Minecraft.getInstance().setScreen(new AttitudeStabilizerScreen(core));
    }

    /** The same mode names the core's screen cycles through. */
    private static String modeKey(int mode) {
        return switch (mode) {
            case FlightControl.ATTITUDE_OFF -> "deepspacedeployer.tune.attitude_off";
            case FlightControl.ATTITUDE_DAMP -> "deepspacedeployer.tune.attitude_damp";
            case FlightControl.ATTITUDE_HOLD -> "deepspacedeployer.tune.attitude_hold";
            default -> "deepspacedeployer.tune.attitude_level";
        };
    }

    private Component modeLabel() {
        return Component.translatable(
                modeKey((int) Math.rint(core.tune(FlightControl.TUNE_ATTITUDE_MODE))));
    }

    @Override
    protected void init() {
        int centre = width / 2;
        int top = height / 2 - (5 * ROW_HEIGHT) / 2;
        mode = addRenderableWidget(Button.builder(modeLabel(), button -> cycleMode())
                .bounds(centre - MODE_WIDTH / 2, top, MODE_WIDTH, 18).build());
        int[] knobs = {FlightControl.TUNE_ATTITUDE_KP, FlightControl.TUNE_ATTITUDE_KD};
        for (int i = 0; i < knobs.length; i++) {
            int index = knobs[i];
            int y = top + (i + 1) * ROW_HEIGHT;
            down[i] = addRenderableWidget(Button.builder(Component.literal("-"), button -> nudge(index, -1))
                    .bounds(centre - VALUE_WIDTH / 2 - BUTTON_WIDTH - 8, y, BUTTON_WIDTH, 18).build());
            up[i] = addRenderableWidget(Button.builder(Component.literal("+"), button -> nudge(index, 1))
                    .bounds(centre + VALUE_WIDTH / 2 + 8, y, BUTTON_WIDTH, 18).build());
        }
        int presetY = top + 3 * ROW_HEIGHT + 6;
        for (int i = 0; i < PRESETS.length; i++) {
            int which = i;
            addRenderableWidget(Button.builder(Component.translatable(presetKey(i)),
                            button -> applyPreset(which))
                    .bounds(centre - 156 + i * 106, presetY, 100, 18).build());
        }
        back = addRenderableWidget(Button.builder(Component.translatable("deepspacedeployer.tune.back"),
                        button -> onClose())
                .bounds(centre - 50, presetY + ROW_HEIGHT + 2, 100, 18).build());
    }

    private void send(int index, double value) {
        PacketDistributor.sendToServer(new PilotPayloads.Tune(core.getBlockPos(), index, value));
    }

    private void nudge(int index, int direction) {
        send(index, core.tune(index) + direction * FlightControl.tuneStep(index));
    }

    /** Turns the mode a notch: off, damped, level, held, and round again. */
    private void cycleMode() {
        double now = Math.rint(core.tune(FlightControl.TUNE_ATTITUDE_MODE));
        double next = now + 1.0 > FlightControl.ATTITUDE_HOLD ? FlightControl.ATTITUDE_OFF : now + 1.0;
        send(FlightControl.TUNE_ATTITUDE_MODE, next);
    }

    /** One message per gain: a preset is two knobs being set, not a mode of its own. */
    private void applyPreset(int which) {
        send(FlightControl.TUNE_ATTITUDE_KP, PRESETS[which][0]);
        send(FlightControl.TUNE_ATTITUDE_KD, PRESETS[which][1]);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (core.isRemoved()) {
            onClose();
            return;
        }
        mode.setMessage(modeLabel());
        super.render(graphics, mouseX, mouseY, partialTick);
        int centre = width / 2;
        graphics.drawCenteredString(font, title, centre, back.getY() - 3 * ROW_HEIGHT - 24, 0xFFFFFF);
        label(graphics, "deepspacedeployer.tune.attitude_mode", mode.getY() + 5);
        label(graphics, "deepspacedeployer.tune.attitude_kp", down[0].getY() + 5);
        label(graphics, "deepspacedeployer.tune.attitude_kd", down[1].getY() + 5);
        graphics.drawCenteredString(font, HullCoreScreen.value(core.tune(FlightControl.TUNE_ATTITUDE_KP)),
                centre - VALUE_WIDTH / 2 - 26, down[0].getY() + 5, 0xE0B362);
        graphics.drawCenteredString(font, HullCoreScreen.value(core.tune(FlightControl.TUNE_ATTITUDE_KD)),
                centre - VALUE_WIDTH / 2 - 26, down[1].getY() + 5, 0xE0B362);
        int hintY = back.getY() + 24;
        graphics.drawCenteredString(font, Component.translatable("deepspacedeployer.tune.stabilizer_hint_1"),
                centre, hintY, 0x808080);
        graphics.drawCenteredString(font, Component.translatable("deepspacedeployer.tune.stabilizer_hint_2"),
                centre, hintY + 11, 0x808080);
    }

    private void label(GuiGraphics graphics, String key, int y) {
        Component name = Component.translatable(key);
        graphics.drawString(font, name, width / 2 - VALUE_WIDTH / 2 - BUTTON_WIDTH - 20 - font.width(name),
                y, 0xA0A0A0);
    }

    /**
     * Closing goes back to the core's own screen rather than out of the settings.
     *
     * <p>This is a page, not a screen: a captain who came in through the multi-tool expects to be able
     * to step back and turn a gain they saw on the way past, and pressing escape out of the whole lot
     * would make the entry button a door that only opens one way.
     */
    @Override
    public void onClose() {
        if (core.isRemoved()) {
            super.onClose();
            return;
        }
        Minecraft.getInstance().setScreen(new HullCoreScreen(core));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
