package com.deepspacedeployer.net;

import com.deepspacedeployer.DeepSpaceDeployer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 客户端 → 服务端：货币银行的一次操作（P2 账户制，不再带卡/公司/面额）。
 *
 * <p>服务端一律重算：余额、目标玩家、金额，客户端发来的只是“意图”。</p>
 *
 * @param action 见下面的 ACTION_* 常量
 * @param amount 取款/转账金额（存入不用）
 * @param target 转账目标玩家名或 UUID（其它操作为空字符串）
 */
public record CurrencyBankPayload(int action, long amount, String target)
        implements CustomPacketPayload {

    /** 背包里所有实体币存进账户 */
    public static final int ACTION_DEPOSIT_ALL = 0;
    /** 按金额取现金 */
    public static final int ACTION_WITHDRAW = 1;
    /** 余额全部取成现金 */
    public static final int ACTION_WITHDRAW_ALL = 2;
    /** 转账给另一个玩家账户 */
    public static final int ACTION_TRANSFER = 3;

    public static final CustomPacketPayload.Type<CurrencyBankPayload> TYPE =
            new CustomPacketPayload.Type<>(
                    ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "currency_bank"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CurrencyBankPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, p) -> {
                        buf.writeVarInt(p.action());
                        buf.writeLong(p.amount());
                        buf.writeUtf(p.target() == null ? "" : p.target(), 64);
                    },
                    buf -> new CurrencyBankPayload(
                            buf.readVarInt(), buf.readLong(), buf.readUtf(64)));

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(CurrencyBankPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer serverPlayer) {
                com.deepspacedeployer.economy.CurrencyBankService.handle(serverPlayer, payload);
            }
        });
    }
}
