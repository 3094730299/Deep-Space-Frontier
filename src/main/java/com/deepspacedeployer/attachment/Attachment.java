package com.deepspacedeployer.attachment;

import com.deepspacedeployer.power.wire.WireKind;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * 一个配件实例（现在是接点：类型 + 它连出去的那几根电线）。
 *
 * <p>数据挂在 {@link AttachmentStore} 里（服务端 SavedData），不再有方块实体；
 * 客户端拿的是同一份结构的副本（见 {@link ClientAttachments}）。</p>
 */
public final class Attachment {

    /** 一根电线：连到哪个接点、什么规格 */
    public record Link(AttachmentKey target, WireKind kind) {
    }

    private final AttachmentType type;
    private final List<Link> links = new ArrayList<>();

    public Attachment(AttachmentType type) {
        this.type = type;
    }

    public AttachmentType type() {
        return this.type;
    }

    public List<Link> links() {
        return this.links;
    }

    public boolean isLinkedTo(AttachmentKey other) {
        for (Link link : this.links) {
            if (link.target().equals(other)) {
                return true;
            }
        }
        return false;
    }

    public void addLink(AttachmentKey target, WireKind kind) {
        for (int i = 0; i < this.links.size(); i++) {
            if (this.links.get(i).target().equals(target)) {
                this.links.set(i, new Link(target, kind));      // 同一对再连一次 = 升级规格
                return;
            }
        }
        this.links.add(new Link(target, kind));
    }

    public boolean removeLink(AttachmentKey target) {
        return this.links.removeIf(link -> link.target().equals(target));
    }

    public boolean hasLinks() {
        return !this.links.isEmpty();
    }

    // ---------------- NBT ----------------

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("type", this.type.id);
        ListTag list = new ListTag();
        for (Link link : this.links) {
            CompoundTag entry = link.target().save();
            entry.putString("kind", link.kind().id);
            list.add(entry);
        }
        tag.put("links", list);
        return tag;
    }

    public static Attachment load(CompoundTag tag) {
        Attachment attachment = new Attachment(AttachmentType.byId(tag.getString("type")));
        ListTag list = tag.getList("links", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            BlockPos pos = BlockPos.of(entry.getLong("pos"));
            var face = AttachmentKey.load(entry).face();
            attachment.links.add(new Link(new AttachmentKey(pos, face), WireKind.byId(entry.getString("kind"))));
        }
        return attachment;
    }
}
