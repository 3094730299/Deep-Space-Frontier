package com.deepspacedeployer.attachment;

import com.deepspacedeployer.power.wire.WireKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 服务端唯一真源：这个世界里所有配件都存在这里（SavedData，跟着存档走）。
 *
 * <p><b>为什么不是方块实体</b>：老板要求接点"不占格子、算被贴方块身上的一个部件"，
 * 那就不能在世界里放方块；数据只能挂到宿主方块之外 —— 最稳的就是这个 SavedData。
 * 好处是任何方块（别的模组的机器、石头、箱子）都能贴，不要求它有方块实体。</p>
 *
 * <p>搬电也在这里做（原先在接点方块实体里）：每 tick 遍历所有"带线"的接点，
 * 每根线只让 {@link AttachmentKey#compareTo} 较小的一端发起。</p>
 */
public class AttachmentStore extends SavedData {

    public static final String FILE_NAME = "deepspacedeployer_attachments";

    private final Map<AttachmentKey, Attachment> attachments = new LinkedHashMap<>();
    /** 缓存"哪几个接点带线"，免得每 tick 全表扫 */
    private final Set<AttachmentKey> linked = new HashSet<>();

    public static AttachmentStore get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(AttachmentStore::new, AttachmentStore::load, null), FILE_NAME);
    }

    // ---------------- 查询 ----------------

    @Nullable
    public Attachment get(AttachmentKey key) {
        return this.attachments.get(key);
    }

    public boolean has(AttachmentKey key) {
        return this.attachments.containsKey(key);
    }

    public Collection<AttachmentKey> keys() {
        return new ArrayList<>(this.attachments.keySet());
    }

    public Map<AttachmentKey, Attachment> entries() {
        return this.attachments;
    }

    public Collection<Map.Entry<AttachmentKey, Attachment>> entriesIn(ChunkPos chunk) {
        List<Map.Entry<AttachmentKey, Attachment>> result = new ArrayList<>();
        for (Map.Entry<AttachmentKey, Attachment> entry : this.attachments.entrySet()) {
            if (new ChunkPos(entry.getKey().pos()).equals(chunk)) {
                result.add(entry);
            }
        }
        return result;
    }

    // ---------------- 增删 ----------------

    public void put(AttachmentKey key, Attachment attachment) {
        this.attachments.put(key, attachment);
        refreshLinked(key, attachment);
        setDirty();
    }

    /** 删掉一个配件，并把别的接点指向它的线也删掉。 */
    public void remove(AttachmentKey key) {
        Attachment removed = this.attachments.remove(key);
        if (removed == null) {
            return;
        }
        this.linked.remove(key);
        for (Attachment.Link link : removed.links()) {
            Attachment other = this.attachments.get(link.target());
            if (other != null && other.removeLink(key)) {
                refreshLinked(link.target(), other);
            }
        }
        setDirty();
    }

    /** 连一根线（两端都记）。返回 true = 新建。 */
    public boolean link(AttachmentKey a, AttachmentKey b, WireKind kind) {
        Attachment from = this.attachments.get(a);
        Attachment to = this.attachments.get(b);
        if (from == null || to == null || a.equals(b)) {
            return false;
        }
        boolean newly = !from.isLinkedTo(b);
        from.addLink(b, kind);
        to.addLink(a, kind);
        refreshLinked(a, from);
        refreshLinked(b, to);
        setDirty();
        return newly;
    }

    private void refreshLinked(AttachmentKey key, Attachment attachment) {
        if (attachment.hasLinks()) {
            this.linked.add(key);
        } else {
            this.linked.remove(key);
        }
    }

    // ---------------- 搬电 ----------------

    public void tick(ServerLevel level) {
        if (this.linked.isEmpty()) {
            return;
        }
        for (AttachmentKey key : List.copyOf(this.linked)) {
            Attachment attachment = this.attachments.get(key);
            if (attachment == null) {
                this.linked.remove(key);
                continue;
            }
            for (Attachment.Link link : List.copyOf(attachment.links())) {
                if (key.compareTo(link.target()) >= 0) {
                    continue;                     // 每根线只结算一次
                }
                transfer(level, key, link);
            }
        }
    }

    private void transfer(ServerLevel level, AttachmentKey own, Attachment.Link link) {
        Attachment far = this.attachments.get(link.target());
        if (far == null) {
            // 对端不见了（被拆/被清）→ 把这条死线删掉，省得一直空转
            this.attachments.get(own).removeLink(link.target());
            setDirty();
            return;
        }
        if (!level.hasChunkAt(own.pos()) || !level.hasChunkAt(link.target().pos())) {
            return;                               // 区块没加载，这一 tick 不搬
        }
        IEnergyStorage a = hostStorage(level, own);
        IEnergyStorage b = hostStorage(level, link.target());
        if (a == null || b == null) {
            return;
        }
        int budget = link.kind().fePerTick;
        if (a.canExtract() && b.canReceive() && a.getEnergyStored() > b.getEnergyStored()) {
            move(a, b, budget);
        } else if (b.canExtract() && a.canReceive() && b.getEnergyStored() > a.getEnergyStored()) {
            move(b, a, budget);
        }
    }

    /** 先模拟再真搬，别白扣。 */
    private static void move(IEnergyStorage from, IEnergyStorage to, int budget) {
        int want = Math.min(budget, from.getEnergyStored());
        if (want <= 0) {
            return;
        }
        int simulated = from.extractEnergy(want, true);
        if (simulated <= 0) {
            return;
        }
        int accepted = to.receiveEnergy(simulated, true);
        if (accepted <= 0) {
            return;
        }
        int real = from.extractEnergy(accepted, false);
        if (real > 0) {
            to.receiveEnergy(real, false);
        }
    }

    /**
     * 宿主方块的电接口。
     *
     * <p>先按"挂的那一面"问（尊重机器的输入/输出面），问不到再问 {@code null}（任一面的通用接口）——
     * 后者是为了兼容那些只在特定面暴露能力的机器（比如我们自己的发电机，轴面不给电）。</p>
     */
    @Nullable
    public static IEnergyStorage hostStorage(ServerLevel level, AttachmentKey key) {
        BlockPos host = key.pos();
        Direction face = key.face();
        IEnergyStorage storage = level.getCapability(Capabilities.EnergyStorage.BLOCK, host, face);
        if (storage == null) {
            storage = level.getCapability(Capabilities.EnergyStorage.BLOCK, host, null);
        }
        return storage;
    }

    // ---------------- 存档 ----------------

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        AttachmentNbt.write(this.attachments.entrySet(), tag);
        return tag;
    }

    public static AttachmentStore load(CompoundTag tag, HolderLookup.Provider registries) {
        AttachmentStore store = new AttachmentStore();
        store.attachments.putAll(AttachmentNbt.read(tag));
        for (Map.Entry<AttachmentKey, Attachment> entry : store.attachments.entrySet()) {
            store.refreshLinked(entry.getKey(), entry.getValue());
        }
        return store;
    }
}
