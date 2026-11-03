package com.deepspacedeployer.net;

import com.deepspacedeployer.DeepSpaceDeployer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 服务端 → 客户端：货币银行状态（P2 账户制）。
 *
 * <p>只带查看者自己的余额——卡槽已经没了，现金槽每份菜单各自一份、走普通槽位同步。</p>
 *
 * @param balance 查看者当前账户余额
 */
public record BankStatePayload(long balance) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<BankStatePayload> TYPE =
            new CustomPacketPayload.Type<>(
                    ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "bank_state"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BankStatePayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, payload) -> buf.writeLong(payload.balance()),
                    buf -> new BankStatePayload(buf.readLong()));

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(BankStatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.deepspacedeployer.client.BankStateClient.accept(payload));
    }
}
