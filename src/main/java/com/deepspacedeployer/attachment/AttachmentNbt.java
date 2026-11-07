package com.deepspacedeployer.attachment;

import com.deepspacedeployer.power.wire.WireKind;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/** 配件集合的 NBT 读写（存档和网络包共用同一套格式，别写两份）。 */
public final class AttachmentNbt {

    private AttachmentNbt() {
    }

    public static void write(Collection<Map.Entry<AttachmentKey, Attachment>> entries, CompoundTag tag) {
        ListTag list = new ListTag();
        for (Map.Entry<AttachmentKey, Attachment> entry : entries) {
            CompoundTag one = entry.getKey().save();
            one.putString("type", entry.getValue().type().id);
            ListTag links = new ListTag();
            for (Attachment.Link link : entry.getValue().links()) {
                CompoundTag linkTag = link.target().save();
                linkTag.putString("kind", link.kind().id);
                links.add(linkTag);
            }
            one.put("links", links);
            list.add(one);
        }
        tag.put("entries", list);
    }

    public static Map<AttachmentKey, Attachment> read(CompoundTag tag) {
        Map<AttachmentKey, Attachment> result = new LinkedHashMap<>();
        ListTag list = tag.getList("entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag one = list.getCompound(i);
            AttachmentKey key = AttachmentKey.load(one);
            Attachment attachment = new Attachment(AttachmentType.byId(one.getString("type")));
            ListTag links = one.getList("links", Tag.TAG_COMPOUND);
            for (int j = 0; j < links.size(); j++) {
                CompoundTag linkTag = links.getCompound(j);
                AttachmentKey target = AttachmentKey.load(linkTag);
                attachment.links().add(new Attachment.Link(target, WireKind.byId(linkTag.getString("kind"))));
            }
            result.put(key, attachment);
        }
        return result;
    }

    public static CompoundTag ofKey(AttachmentKey key, Attachment attachment) {
        Map<AttachmentKey, Attachment> single = new LinkedHashMap<>();
        single.put(key, attachment);
        CompoundTag tag = new CompoundTag();
        write(single.entrySet(), tag);
        return tag;
    }

    public static BlockPos posOf(CompoundTag tag) {
        ListTag list = tag.getList("entries", Tag.TAG_COMPOUND);
        return list.isEmpty() ? BlockPos.ZERO : AttachmentKey.load(list.getCompound(0)).pos();
    }
}
