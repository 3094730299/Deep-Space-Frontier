package com.deepspacedeployer.impact;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * A radio set: a frequency, a cipher key, and the antennas wired to it.
 *
 * <p>Radios talk to each other rather than to the server-wide chat. Two of them hear each other when
 * three things line up: the same frequency, the same key, and both within range of each other. That
 * is the whole of the "encryption" - a key is a password on the channel, and a set that does not
 * hold it never receives the traffic.
 *
 * <p>Range comes from the antennas: nothing wired up means a short shout across the camp, and each
 * aerial wired in from the box adds to it, the taller the mast the more it adds.
 */
public class RadioBlockEntity extends BlockEntity implements software.bernie.geckolib.animatable.GeoAnimatable {
    private final software.bernie.geckolib.animatable.instance.AnimatableInstanceCache geoCache =
            software.bernie.geckolib.util.GeckoLibUtil.createInstanceCache(this);

    @Override
    public void registerControllers(software.bernie.geckolib.animation.AnimatableManager.ControllerRegistrar controllers) {
    }

    @Override
    public software.bernie.geckolib.animatable.instance.AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }

    @Override
    public double getTick(Object animatable) {
        return this.level == null ? 0.0D : this.level.getGameTime();
    }


    /** Range in blocks with no aerial at all. An aerial wires the set to the whole map. */
    public static final int BASE_RANGE = 48;
    /** What a set with an aerial reaches. */
    public static final int UNLIMITED_RANGE = Integer.MAX_VALUE;
    /** Aerials one set will accept. */
    public static final int MAX_ANTENNAS = 8;
    /** How far up a mast is measured. */
    private static final int MAX_MAST = 16;
    /** Players this close to a receiving set hear the message. */
    private static final double HEARING_DISTANCE = 16.0;

    /** Which channel each player has a panel open on, 0 meaning none. */
    private static final Map<UUID, Integer> LISTENING = new java.util.concurrent.ConcurrentHashMap<>();
    /** Lines a set keeps on its ticker tape. */
    private static final int MAX_TRAFFIC = 48;

    /** Every loaded set, so a message can find its listeners without walking the world. */
    private static final Set<RadioBlockEntity> LOADED = Collections.newSetFromMap(new WeakHashMap<>());

    /** Frequencies are 1..999, like the dial on the front. */
    public static final int MIN_CHANNEL = 1;
    public static final int MAX_CHANNEL = 999;

    private int channel = 1;
    private String key = "";
    /** What this station calls itself; the name is put in front of everything it sends. */
    private String station = "";
    private final List<BlockPos> antennas = new ArrayList<>();
    /**
     * The station's own ticker tape: the last lines it sent or heard, in
     * {@code station\u0001who\u0001text} form. Kept on the set rather than in the panel, so closing
     * the panel no longer throws the traffic away.
     */
    private final List<String> traffic = new ArrayList<>();

    public RadioBlockEntity(BlockPos pos, BlockState state) {
        super(ImpactDrillRegistry.RADIO_BE.get(), pos, state);
    }

    public int channel() {
        return channel;
    }

    public String key() {
        return key;
    }

    public List<BlockPos> antennas() {
        return antennas;
    }

    public void setChannel(int value) {
        channel = Math.max(MIN_CHANNEL, Math.min(MAX_CHANNEL, value));
        setChanged();
    }

    public void setKey(String value) {
        key = value == null ? "" : value.trim();
        setChanged();
    }

    public String station() {
        return station;
    }

    public void setStation(String value) {
        station = value == null ? "" : value.trim();
        if (station.length() > 24) {
            station = station.substring(0, 24);
        }
        setChanged();
    }

    /** What goes in front of a message: the station's own name, or a plain placeholder. */
    public Component callSign() {
        return station.isBlank() ? Component.translatable("block.impact_drill.radio") : Component.literal(station);
    }

    /** The ticker tape, oldest first: the panel shows these when it is opened again. */
    public List<String> traffic() {
        return traffic;
    }

    /** Files a line on the tape, dropping the oldest once it is full. */
    public void log(String fromStation, String who, String text) {
        traffic.add((fromStation == null ? "" : fromStation) + '\u0001' + who + '\u0001' + text);
        while (traffic.size() > MAX_TRAFFIC) {
            traffic.remove(0);
        }
        setChanged();
    }

    /** Told by the panel: which channel this player is listening to, 0 when the panel closes. */
    public static void setListening(Player player, int channel) {
        if (player == null) {
            return;
        }
        if (channel <= 0) {
            LISTENING.remove(player.getUUID());
        } else {
            LISTENING.put(player.getUUID(), channel);
        }
    }

    /** Ties an aerial to this set, if it is close enough to run a wire to and there is room. */
    public boolean addAntenna(BlockPos mast) {
        if (antennas.contains(mast) || antennas.size() >= MAX_ANTENNAS) {
            return false;
        }
        if (SableCompat.worldCenter(level, worldPosition).distanceTo(SableCompat.worldCenter(level, mast)) > 32.0) {
            return false;
        }
        antennas.add(mast);
        setChanged();
        return true;
    }

    public void clearAntennas() {
        antennas.clear();
        setChanged();
    }

    /**
     * How far this set reaches. One aerial is enough to put the set on the whole map: the mast is
     * what makes it a proper station rather than a shout across the camp.
     */
    public int range() {
        return antennas.isEmpty() ? BASE_RANGE : UNLIMITED_RANGE;
    }

    /** True when the set has an aerial wired in, which is what makes its reach unlimited. */
    public boolean hasAerial() {
        return !antennas.isEmpty();
    }

    /** Drops aerials that are no longer standing, so the range cannot outlive the mast. */
    public void tick() {
        if (level == null || level.isClientSide) {
            return;
        }
        if (level.getGameTime() % 40L != 0L) {
            return;
        }
        if (antennas.removeIf(mast -> !(level.getBlockState(mast).getBlock() instanceof AntennaBlock))) {
            setChanged();
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            LOADED.add(this);
        }
    }

    @Override
    public void setRemoved() {
        LOADED.remove(this);
        super.setRemoved();
    }

    /** How the reach reads on screen: a number of blocks, or the word for "no limit". */
    public static Component reach(RadioBlockEntity radio) {
        return radio.hasAerial()
                ? Component.translatable("deepspacedeployer.radio.unlimited")
                : Component.translatable("deepspacedeployer.radio.range", radio.range());
    }

    /**
     * Passes a message to every set that is tuned the same way and near enough, and tells the
     * players standing by those sets about it.
     */
    public static void relay(Level level, RadioBlockEntity from, String text, Player sender) {
        if (!(level instanceof ServerLevel serverLevel) || text.isBlank()) {
            return;
        }
        String body = text.length() > 200 ? text.substring(0, 200) : text;
        String who = sender == null ? "?" : sender.getName().getString();
        String sign = from.station.isBlank() ? "" : from.station;
        int senderRange = from.range();
        // Each player is told once per message however many sets they stand between, and where the
        // line lands depends on what they are doing: a panel up on this channel gets it in the log,
        // anybody else within earshot of a receiving set gets it in chat.
        Set<UUID> told = new HashSet<>();
        for (RadioBlockEntity other : List.copyOf(LOADED)) {
            if (other.level != level || other.channel != from.channel || !other.key.equalsIgnoreCase(from.key)) {
                continue;
            }
            double distance = SableCompat.worldCenter(level, from.worldPosition)
                    .distanceTo(SableCompat.worldCenter(level, other.worldPosition));
            if (distance > Math.min(senderRange, other.range())) {
                continue;
            }
            // the receiving set files it whether or not anybody has its panel up
            other.log(sign, who, body);
            Vec3 at = SableCompat.worldCenter(level, other.worldPosition);
            for (ServerPlayer player : serverLevel.players()) {
                if (player.level() != level || player.position().distanceTo(at) > HEARING_DISTANCE) {
                    continue;
                }
                if (!told.add(player.getUUID())) {
                    continue;
                }
                if (LISTENING.getOrDefault(player.getUUID(), 0) == other.channel) {
                    PacketDistributor.sendToPlayer(player,
                            new RadioPayloads.Incoming(other.channel, sign, who, body));
                } else {
                    player.sendSystemMessage(Component.translatable("deepspacedeployer.radio.received",
                            other.callSign(), who, body).withStyle(style -> style.withColor(0x6FD3C7)));
                }
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Channel", channel);
        tag.putString("Key", key);
        tag.putString("Station", station);
        tag.putString("Traffic", String.join("\n", traffic));
        tag.putLongArray("Antennas", antennas.stream().mapToLong(BlockPos::asLong).toArray());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Channel")) {
            channel = Math.max(MIN_CHANNEL, Math.min(MAX_CHANNEL, tag.getInt("Channel")));
        }
        if (tag.contains("Key")) {
            key = tag.getString("Key");
        }
        if (tag.contains("Station")) {
            station = tag.getString("Station");
        }
        traffic.clear();
        if (tag.contains("Traffic")) {
            for (String line : tag.getString("Traffic").split("\n")) {
                if (!line.isBlank() && traffic.size() < MAX_TRAFFIC) {
                    traffic.add(line);
                }
            }
        }
        antennas.clear();
        for (long packed : tag.getLongArray("Antennas")) {
            antennas.add(BlockPos.of(packed));
        }
    }
}
