package com.deepspacedeployer.impact.client;

import com.deepspacedeployer.impact.RadioPayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * The station's front panel: the frequency, the key for the channel, the name the station goes by,
 * the traffic log, and the box the player types into. Everything in the log arrived over the air,
 * and a set tuned elsewhere never hears it.
 */
public class RadioScreen extends Screen {

    /** Solid colours: a see-through panel over the blurred world is what made the text muddy. */
    private static final int PANEL = 0xFF0E1216;
    private static final int PANEL_DARK = 0xFF05070A;
    private static final int EDGE = 0xFF7FE3D7;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int DIM = 0xFFB9C2CC;
    private static final int LOG_LINES = 12;
    private static final int MAX_LOG = 200;

    private final BlockPos pos;
    private final int range;
    private final List<String> log = new ArrayList<>();

    private int channel;
    private String key;
    private String station;
    private EditBox channelBox;
    private EditBox keyBox;
    private EditBox stationBox;
    private EditBox messageBox;

    /** {@code history} is the set's ticker tape: {@code station\u0001who\u0001text} lines, or empty. */
    public RadioScreen(BlockPos pos, int channel, String key, String station, int range, String history) {
        super(Component.translatable("block.impact_drill.radio"));
        this.pos = pos;
        this.channel = channel;
        this.key = key;
        this.station = station == null ? "" : station;
        this.range = range;
        if (history != null && !history.isBlank()) {
            for (String line : history.split("\n")) {
                String[] parts = line.split("\u0001");
                if (parts.length == 3) {
                    log.add(format(parts[0], parts[1], parts[2]));
                }
            }
        }
    }

    /** One line of traffic, the way it reads both in the log and in chat. */
    private String format(String fromStation, String who, String text) {
        String sign = fromStation == null || fromStation.isBlank() ? getTitle().getString() : fromStation;
        return "[" + sign + "] " + who + ": " + text;
    }

    public int channel() {
        return channel;
    }

    /** A line that arrived on the air. */
    public void append(String gotStation, String who, String text) {
        log.add(format(gotStation, who, text));
        while (log.size() > MAX_LOG) {
            log.remove(0);
        }
    }

    @Override
    protected void init() {
        int left = width / 2 - 110;
        int top = height / 2 - 90;
        channelBox = new EditBox(font, left, top + 14, 44, 18, Component.translatable("deepspacedeployer.radio.frequency"));
        channelBox.setValue(String.valueOf(channel));
        addRenderableWidget(channelBox);

        keyBox = new EditBox(font, left + 48, top + 14, 66, 18, Component.translatable("deepspacedeployer.radio.key"));
        keyBox.setValue(key);
        addRenderableWidget(keyBox);

        stationBox = new EditBox(font, left + 118, top + 14, 90, 18,
                Component.translatable("deepspacedeployer.radio.station"));
        stationBox.setValue(station);
        addRenderableWidget(stationBox);

        messageBox = new EditBox(font, left, top + 150, 132, 18, Component.translatable("deepspacedeployer.radio.message"));
        addRenderableWidget(messageBox);

        // send and tune both live on the message row: the send button is the one that had gone missing
        addRenderableWidget(Button.builder(Component.translatable("deepspacedeployer.radio.send"), button -> send())
                .bounds(left + 136, top + 150, 44, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("deepspacedeployer.radio.tune"), button -> tune())
                .bounds(left + 184, top + 150, 44, 18).build());
    }

    /** Enter in the message box sends, so the button is not the only way to key a message in. */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER && messageBox.isFocused()) {
            send();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /** Sends the dial, the key and the name off, and says which channel this panel is listening on. */
    private void tune() {
        int dialled;
        try {
            dialled = Integer.parseInt(channelBox.getValue().trim());
        } catch (NumberFormatException wrong) {
            dialled = channel;
        }
        channel = Math.max(1, Math.min(999, dialled));
        key = keyBox.getValue().trim();
        station = stationBox.getValue().trim();
        channelBox.setValue(String.valueOf(channel));
        PacketDistributor.sendToServer(new RadioPayloads.Configure(pos, channel, key, station));
        PacketDistributor.sendToServer(new RadioPayloads.Listen(channel));
    }

    private void send() {
        String text = messageBox.getValue().trim();
        if (text.isEmpty()) {
            return;
        }
        messageBox.setValue("");
        tune();
        PacketDistributor.sendToServer(new RadioPayloads.Send(pos, text));
    }

    @Override
    public void onClose() {
        // the set stops routing lines into this panel's log the moment it is put down
        PacketDistributor.sendToServer(new RadioPayloads.Listen(0));
        super.onClose();
    }

    /**
     * The vanilla background is a blurred, darkened copy of the world, and {@code Screen.render}
     * calls this every frame on top of whatever the screen has drawn: leaving it in place is what
     * washed the panel and its text out. The panel draws its own background instead.
     */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = width / 2 - 110;
        int top = height / 2 - 90;
        graphics.fill(left - 10, top - 26, left + 230, top + 178, PANEL);
        graphics.renderOutline(left - 10, top - 26, 240, 204, EDGE);

        // every line of text carries its shadow, which is what keeps it legible at this size
        graphics.drawString(font, getTitle(), left, top - 16, EDGE, true);
        graphics.drawString(font, range > 100000
                        ? Component.translatable("deepspacedeployer.radio.unlimited")
                        : Component.translatable("deepspacedeployer.radio.range", String.valueOf(range)),
                left + 40, top - 16, DIM, true);
        graphics.drawString(font, Component.translatable("deepspacedeployer.radio.frequency"), left, top + 2, DIM, true);
        graphics.drawString(font, Component.translatable("deepspacedeployer.radio.key"), left + 48, top + 2, DIM, true);
        graphics.drawString(font, Component.translatable("deepspacedeployer.radio.station"), left + 118, top + 2, DIM, true);

        graphics.fill(left - 6, top + 38, left + 226, top + 146, PANEL_DARK);
        graphics.renderOutline(left - 6, top + 38, 232, 108, 0xFF2C333B);
        int y = top + 42;
        int first = Math.max(0, log.size() - LOG_LINES);
        for (int i = first; i < log.size(); i++) {
            graphics.drawString(font, log.get(i), left, y, TEXT, true);
            y += 8;
        }
        graphics.drawString(font, Component.translatable("deepspacedeployer.radio.message"), left, top + 138, DIM, true);

        // widgets last, so the boxes and buttons sit on top of the panel rather than under it
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
