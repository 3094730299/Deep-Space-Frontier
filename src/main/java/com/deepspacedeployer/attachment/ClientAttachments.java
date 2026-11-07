package com.deepspacedeployer.attachment;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 客户端缓存（服务端每次发"某个区块的全部配件"过来，这里整块替换）。
 *
 * <p>故意不引用任何 client-only 类：{@code AttachmentPayload.handle} 会摸到它，
 * 保持"普通类"就不会在专用服务器上炸。</p>
 */
public final class ClientAttachments {

    private static final Map<AttachmentKey, Attachment> BY_KEY = new LinkedHashMap<>();
    private static final Map<ChunkPos, Set<AttachmentKey>> BY_CHUNK = new HashMap<>();

    private ClientAttachments() {
    }

    /** 整个区块替换（服务端发来的一定是这个区块的<b>全量</b>）。 */
    public static synchronized void applyChunk(ChunkPos chunk, CompoundTag data) {
        clearChunk(chunk);
        Map<AttachmentKey, Attachment> parsed = AttachmentNbt.read(data);
        Set<AttachmentKey> keys = new HashSet<>();
        for (Map.Entry<AttachmentKey, Attachment> entry : parsed.entrySet()) {
            BY_KEY.put(entry.getKey(), entry.getValue());
            keys.add(entry.getKey());
            BY_CHUNK.computeIfAbsent(new ChunkPos(entry.getKey().pos()), ignored -> new HashSet<>())
                    .add(entry.getKey());
        }
        if (!keys.isEmpty()) {
            BY_CHUNK.put(chunk, keys);
        }
    }

    public static synchronized void clearChunk(ChunkPos chunk) {
        Set<AttachmentKey> keys = BY_CHUNK.remove(chunk);
        if (keys == null) {
            return;
        }
        for (AttachmentKey key : keys) {
            BY_KEY.remove(key);
        }
    }

    public static synchronized Attachment get(AttachmentKey key) {
        return BY_KEY.get(key);
    }

    public static synchronized Collection<AttachmentKey> keys() {
        return new java.util.ArrayList<>(BY_KEY.keySet());
    }
}
