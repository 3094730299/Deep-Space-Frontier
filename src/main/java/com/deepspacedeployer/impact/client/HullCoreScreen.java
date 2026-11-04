package com.deepspacedeployer.impact.client;

import com.deepspacedeployer.impact.FlightControl;
import com.deepspacedeployer.impact.HullCoreBlockEntity;
import com.deepspacedeployer.impact.PilotPayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Locale;

/**
 * The flight control's settings, opened with the multi-tool.
 *
 * <p>The law's own knobs, a minus and a plus each, and the number they are set to - read off the core
 * itself every time the frame is drawn rather than kept here, so what is on screen is what the ship is
 * actually flying with. Pressing a button asks the core to move that knob and does not move anything
 * itself: the core clamps what it is willing to be set to, and the number that comes back in the next
 * sync is the number that shows, which is how a captain can see that they have run into a limit
 * instead of watching a number that lies.
 *
 * <p>The steps are deliberately small, and the gravity one is very small. This is a screen somebody
 * will use while hovering - one press of a coarse step is a shove, and on a ship the size of a house
 * a shove is a hundred metres of sky before the next click.
 *
 * <p>Below the knobs is the list of modules: what the pack's other flight controller builds as blocks
 * of its own, this core keeps as settings. A module's row carries its name, its mode as a button a
 * captain can cycle without going in, and a way in to the rest of it. The knobs that belong to a
 * module are not shown here - they are on that module's own screen, reached through the row - which is
 * what keeps this one the length it always was as more modules arrive.
 */
public class HullCoreScreen extends Screen {

    /** The core being adjusted, held by reference so a block that is broken cannot be dialled. */
    private final HullCoreBlockEntity core;
    private final Component[] names = new Component[FlightControl.TUNE_BASIC_COUNT];
    /** One button per knob per direction, so the layout can be walked when the window is resized. */
    private final Button[] down = new Button[FlightControl.TUNE_BASIC_COUNT];
    private final Button[] up = new Button[FlightControl.TUNE_BASIC_COUNT];
    private Button stabilizerMode;
    private Button stabilizerEnter;
    private Button reset;

    private static final int ROW_HEIGHT = 22;
    private static final int BUTTON_WIDTH = 20;
    private static final int VALUE_WIDTH = 64;
    private static final int MODE_WIDTH = 96;

    public HullCoreScreen(HullCoreBlockEntity core) {
        super(Component.translatable("deepspacedeployer.tune.title"));
        this.core = core;
        for (int i = 0; i < names.length; i++) {
            names[i] = Component.translatable(key(i));
        }
    }

    /** Opens the settings for a core, on the client. */
    public static void open(HullCoreBlockEntity core) {
        net.minecraft.client.Minecraft.getInstance().setScreen(new HullCoreScreen(core));
    }

    /**
     * The knobs' names, in the order the law and the core both use.
     *
     * <p>Spelled out whole rather than assembled from a prefix: the language checker reads the code
     * for the keys it asks for, and a key built out of two pieces is a key nothing checks against the
     * language files.
     */
    private static String key(int index) {
        return switch (index) {
            case FlightControl.TUNE_SPIN -> "deepspacedeployer.tune.spin";
            case FlightControl.TUNE_HOVER -> "deepspacedeployer.tune.hover";
            case FlightControl.TUNE_GRAVITY -> "deepspacedeployer.tune.gravity";
            case FlightControl.TUNE_TRIM -> "deepspacedeployer.tune.trim";
            default -> "deepspacedeployer.tune.momentum";
        };
    }

    /** The mode names the stabiliser's row cycles through, in the order the law numbers them. */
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
        int rows = FlightControl.TUNE_BASIC_COUNT;
        // the module list sits under the knobs and above the reset, so the block is three rows taller
        int top = height / 2 - ((rows + 3) * ROW_HEIGHT) / 2;
        for (int i = 0; i < rows; i++) {
            int index = i;
            int y = top + i * ROW_HEIGHT;
            down[i] = addRenderableWidget(Button.builder(Component.literal("-"), button -> nudge(index, -1))
                    .bounds(centre - VALUE_WIDTH / 2 - BUTTON_WIDTH - 8, y, BUTTON_WIDTH, 18).build());
            up[i] = addRenderableWidget(Button.builder(Component.literal("+"), button -> nudge(index, 1))
                    .bounds(centre + VALUE_WIDTH / 2 + 8, y, BUTTON_WIDTH, 18).build());
        }
        int moduleY = top + rows * ROW_HEIGHT + 6;
        stabilizerMode = addRenderableWidget(Button.builder(modeLabel(), button -> cycleStabiliser())
                .bounds(centre - MODE_WIDTH / 2, moduleY, MODE_WIDTH, 18).build());
        stabilizerEnter = addRenderableWidget(Button.builder(Component.literal(">"), button ->
                        AttitudeStabilizerScreen.open(core))
                .bounds(centre + MODE_WIDTH / 2 + 6, moduleY, BUTTON_WIDTH, 18).build());
        reset = addRenderableWidget(Button.builder(Component.translatable("deepspacedeployer.tune.reset"),
                        button -> {
                            // one message per knob: there is no "put it all back" packet, because
                            // every knob the core knows how to set is set one at a time anyway - and
                            // that includes the stabiliser's mode and gains, which is the point of
                            // asking for all of it back rather than the five on this screen
                            for (int i = 0; i < FlightControl.TUNE_COUNT; i++) {
                                PacketDistributor.sendToServer(new PilotPayloads.Tune(
                                        core.getBlockPos(), i, 1.0));
                            }
                        })
                .bounds(centre - 50, moduleY + ROW_HEIGHT + 2, 100, 18).build());
    }

    /** Moves one knob by its own step, and sends the number the captain wants the core to hold. */
    private void nudge(int index, int direction) {
        double wanted = core.tune(index) + direction * FlightControl.tuneStep(index);
        PacketDistributor.sendToServer(new PilotPayloads.Tune(core.getBlockPos(), index, wanted));
    }

    /** Turns the stabiliser a notch: off, damped, level, held, and round again. */
    private void cycleStabiliser() {
        double now = Math.rint(core.tune(FlightControl.TUNE_ATTITUDE_MODE));
        double next = now + 1.0 > FlightControl.ATTITUDE_HOLD ? FlightControl.ATTITUDE_OFF : now + 1.0;
        PacketDistributor.sendToServer(new PilotPayloads.Tune(
                core.getBlockPos(), FlightControl.TUNE_ATTITUDE_MODE, next));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (core.isRemoved()) {
            // the console was broken or unloaded out from under the screen: closing is the only honest
            // thing to do, because every button on it would now be dialling a block that is not there
            onClose();
            return;
        }
        // the stabiliser's button shows the mode the core is actually in, not the one last clicked
        stabilizerMode.setMessage(modeLabel());
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, reset.getY() - (3 * ROW_HEIGHT) - 12, 0xFFFFFF);
        for (int i = 0; i < names.length; i++) {
            int y = down[i].getY() + 5;
            graphics.drawString(font, names[i], width / 2 - VALUE_WIDTH / 2 - BUTTON_WIDTH - 20
                    - font.width(names[i]), y, 0xA0A0A0);
            graphics.drawCenteredString(font, value(core.tune(i)), width / 2, y, 0xE0B362);
        }
        int moduleY = stabilizerMode.getY() + 5;
        Component module = Component.translatable("deepspacedeployer.tune.stabilizer");
        graphics.drawString(font, module, width / 2 - MODE_WIDTH / 2 - 8 - font.width(module),
                moduleY, 0x8FD0FF);
        int hintY = reset.getY() + 24;
        graphics.drawCenteredString(font, Component.translatable("deepspacedeployer.tune.hint_1"),
                width / 2, hintY, 0x808080);
        graphics.drawCenteredString(font, Component.translatable("deepspacedeployer.tune.hint_2"),
                width / 2, hintY + 11, 0x808080);
        graphics.drawCenteredString(font, Component.translatable("deepspacedeployer.tune.hint_3",
                        step(FlightControl.tuneStep(FlightControl.TUNE_GRAVITY))),
                width / 2, hintY + 22, 0x808080);
    }

    /** Three decimals, always, so a step of two thousandths is visible as a step. */
    static String value(double number) {
        return String.format(Locale.ROOT, "%.3f", number);
    }

    private static String step(double number) {
        return String.format(Locale.ROOT, "%.3f", number);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
