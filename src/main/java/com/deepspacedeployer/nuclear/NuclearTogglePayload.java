package com.deepspacedeployer.nuclear;

import com.deepspacedeployer.DeepSpaceDeployer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 界面上的发电开关。 */
public record NuclearTogglePayload(BlockPos pos) implements CustomPacketPayload {

    public static final Type<NuclearTogglePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "nuclear_toggle"));

    public static final StreamCodec<FriendlyByteBuf, NuclearTogglePayload> CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, NuclearTogglePayload::pos,
                    NuclearTogglePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(NuclearTogglePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player().level()
                    .getBlockEntity(payload.pos()) instanceof NuclearFuelStorageBlockEntity storage) {
                storage.toggleEnabled();
            }
        });
    }
}
