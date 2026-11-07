package com.deepspacedeployer.attachment;

import com.deepspacedeployer.net.AttachmentPayload;
import com.deepspacedeployer.power.wire.WireKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * 配件的门面：服务端走 {@link AttachmentStore}，客户端走 {@link ClientAttachments}，
 * 调用方不关心在哪一侧。
 *
 * <p>另外还有两件"几何"的事：</p>
 * <ul>
 *   <li>{@link #box}：配件占据的小盒子（瞄准和渲染共用同一份尺寸，别各写一套）</li>
 *   <li>{@link #findTargeted}：玩家准星是不是正对着某个配件 —— 没有方块，原版瞄不到，
 *       只能先用 {@code level.clip} 找到准星打到哪个方块，再用小盒子和视线求交</li>
 * </ul>
 */
public final class Attachments {

    private Attachments() {
    }

    // ---------------- 数据源 ----------------

    @Nullable
    public static Attachment get(Level level, AttachmentKey key) {
        if (level.isClientSide) {
            return ClientAttachments.get(key);
        }
        return level instanceof ServerLevel serverLevel
                ? AttachmentStore.get(serverLevel).get(key)
                : null;
    }

    public static Collection<AttachmentKey> keys(Level level) {
        if (level.isClientSide) {
            return ClientAttachments.keys();
        }
        return level instanceof ServerLevel serverLevel
                ? AttachmentStore.get(serverLevel).keys()
                : new ArrayList<>();
    }

    // ---------------- 几何 ----------------

    /**
     * 配件的盒子：横截面 {@code width} 见方，沿法线从"往方块里凹 {@code inset}"到"往外凸 {@code protrude}"。
     *
     * <p>凸出来那点必须留：完全陷进方块里会被方块面挡住，既看不见也点不到。</p>
     */
    public static AABB box(AttachmentKey key, AttachmentType type) {
        Direction face = key.face();
        Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());
        double half = type.widthPixels / 32.0D;                 // 像素 → 半宽（1 格 = 16 像素）
        double inset = type.insetPixels / 16.0D;
        double protrude = type.protrudePixels / 16.0D;
        Vec3 center = Vec3.atCenterOf(key.pos())
                .add(normal.scale(0.5D + (protrude - inset) / 2.0D));
        double alongHalf = (protrude + inset) / 2.0D;
        double ex;
        double ey;
        double ez;
        switch (face.getAxis()) {
            case Y -> {
                ex = half;
                ey = alongHalf;
                ez = half;
            }
            case X -> {
                ex = alongHalf;
                ey = half;
                ez = half;
            }
            default -> {
                ex = half;
                ey = half;
                ez = alongHalf;
            }
        }
        return new AABB(center.x - ex, center.y - ey, center.z - ez,
                center.x + ex, center.y + ey, center.z + ez);
    }

    /**
     * 玩家准星正对着的配件（没有就 {@code null}）。
     *
     * <p>先 {@code level.clip} 找到准星打到的方块，再只测<b>那个方块的 6 个面</b> ——
     * 配件长在宿主身上，不用扫世界。</p>
     */
    @Nullable
    public static AttachmentKey findTargeted(Level level, Player player) {
        double reach = player.blockInteractionRange();
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 end = eye.add(player.getViewVector(1.0F).scale(reach));
        BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        BlockPos pos = hit.getBlockPos();
        AttachmentKey best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Direction face : Direction.values()) {
            AttachmentKey key = new AttachmentKey(pos, face);
            Attachment attachment = get(level, key);
            if (attachment == null) {
                continue;
            }
            Optional<Vec3> clip = box(key, attachment.type()).clip(eye, end);
            if (clip.isEmpty()) {
                continue;
            }
            double distance = clip.get().distanceToSqr(eye);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = key;
            }
        }
        return best;
    }

    // ---------------- 服务端改动（改完自动同步给看着这块的玩家） ----------------

    public static void put(ServerLevel level, AttachmentKey key, Attachment attachment) {
        AttachmentStore.get(level).put(key, attachment);
        syncChunk(level, new ChunkPos(key.pos()));
    }

    /** 拆配件：连带把它连出去的线在对端也删掉。 */
    public static void remove(ServerLevel level, AttachmentKey key) {
        AttachmentStore.get(level).remove(key);
        syncChunk(level, new ChunkPos(key.pos()));
    }

    public static boolean link(ServerLevel level, AttachmentKey a, AttachmentKey b, WireKind kind) {
        boolean newly = AttachmentStore.get(level).link(a, b, kind);
        ChunkPos first = new ChunkPos(a.pos());
        ChunkPos second = new ChunkPos(b.pos());
        syncChunk(level, first);
        if (!first.equals(second)) {
            syncChunk(level, second);
        }
        return newly;
    }

    /** 服务端每 tick 调一次：沿所有电线搬电。 */
    public static void tick(ServerLevel level) {
        AttachmentStore.get(level).tick(level);
    }

    /** 把某个区块的全部配件发给正在看这个区块的玩家（整块替换，客户端不做增量）。 */
    public static void syncChunk(ServerLevel level, ChunkPos chunk) {
        PacketDistributor.sendToPlayersTrackingChunk(level, chunk, payloadFor(level, chunk));
    }

    /** 单独发给一个玩家（刚进视野时用）。 */
    public static void sendChunkTo(ServerLevel level, ServerPlayer player, ChunkPos chunk) {
        PacketDistributor.sendToPlayer(player, payloadFor(level, chunk));
    }

    private static AttachmentPayload payloadFor(ServerLevel level, ChunkPos chunk) {
        CompoundTag tag = new CompoundTag();
        Collection<Map.Entry<AttachmentKey, Attachment>> entries =
                AttachmentStore.get(level).entriesIn(chunk);
        AttachmentNbt.write(entries, tag);
        return new AttachmentPayload(chunk.x, chunk.z, tag);
    }
}
