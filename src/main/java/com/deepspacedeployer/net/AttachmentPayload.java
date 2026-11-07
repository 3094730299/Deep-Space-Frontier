package com.deepspacedeployer.net;

import com.deepspacedeployer.DeepSpaceDeployer;
import com.deepspacedeployer.attachment.ClientAttachments;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 服务端 → 客户端：一个区块里的<b>全部</b>配件（整块替换，不做增量）。
 *
 * <p>载荷直接塞 NBT（{@code AttachmentNbt} 那套格式）：配件结构以后要长（更多部件类型、
 * 每种的私有数据），用 NBT 省得每次加字段都改 codec、加协议版本。</p>
 */
public record AttachmentPayload(int chunkX, int chunkZ, CompoundTag data) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<AttachmentPayload> TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "attachments"));

    public static final StreamCodec<RegistryFriendlyByteBuf, AttachmentPayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> {
                        buf.writeVarInt(payload.chunkX());
                        buf.writeVarInt(payload.chunkZ());
                        buf.writeNbt(payload.data());
                    },
                    buf -> new AttachmentPayload(buf.readVarInt(), buf.readVarInt(), buf.readNbt()));

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(AttachmentPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientAttachments.applyChunk(
                new ChunkPos(payload.chunkX(), payload.chunkZ()),
                payload.data() == null ? new CompoundTag() : payload.data()));
    }
}
