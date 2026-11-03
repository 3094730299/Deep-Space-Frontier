package com.deepspacedeployer.economy;

import com.deepspacedeployer.blockentity.CurrencyBankBlockEntity;
import com.deepspacedeployer.net.CurrencyBankPayload;
import com.deepspacedeployer.registry.ModBlocks;
import com.mojang.authlib.GameProfile;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.GameProfileCache;

import java.util.Optional;
import java.util.UUID;

/**
 * 深空货币银行（服务端逻辑，P2 账户制）。
 *
 * <p>三个动作，全部在服务端重算，客户端只发意图：</p>
 * <ol>
 *   <li><b>全部存入</b>：背包里的实体币按面额 1:1 进账户（0% 税，没有卡）；</li>
 *   <li><b>取出</b>：账户 → 实体币，按 100/50/20/10/5/1 拆开，背包满则掉地上；</li>
 *   <li><b>转账</b>：账户 → 账户，按玩家名 / UUID 找目标，不收税。</li>
 * </ol>
 *
 * <p>现金槽的自动存入不在这里：那是菜单每 tick 做的（{@code CurrencyBankMenu#broadcastChanges}），
 * 这样鼠标拖钱进槽也会立刻入账。</p>
 */
public final class CurrencyBankService {

    public static void handle(ServerPlayer player, CurrencyBankPayload p) {
        CurrencyBankBlockEntity bank = findBank(player);
        if (bank == null) {
            error(player, "msg.deepspacedeployer.bank_not_near");
            return;
        }
        switch (p.action()) {
            case CurrencyBankPayload.ACTION_DEPOSIT_ALL -> depositAll(player, bank);
            case CurrencyBankPayload.ACTION_WITHDRAW -> withdraw(player, bank, p.amount());
            case CurrencyBankPayload.ACTION_WITHDRAW_ALL -> withdrawAll(player, bank);
            case CurrencyBankPayload.ACTION_TRANSFER -> transfer(player, bank, p);
            default -> error(player, "msg.deepspacedeployer.bank_bad_action");
        }
    }

    // ---------------- 存入 ----------------

    private static void depositAll(ServerPlayer player, CurrencyBankBlockEntity bank) {
        long added = bank.depositInventory(player);
        if (added <= 0L) {
            error(player, "msg.deepspacedeployer.bank_no_cash");
            return;
        }
        sync(player, bank);
        success(player, "msg.deepspacedeployer.bank_deposit_ok", added, bank.balanceOf(player));
    }

    // ---------------- 取出 ----------------

    private static void withdraw(ServerPlayer player, CurrencyBankBlockEntity bank, long amount) {
        if (amount <= 0L) {
            error(player, "msg.deepspacedeployer.bank_amount_invalid");
            return;
        }
        long got = bank.withdraw(player, amount);
        if (got <= 0L) {
            error(player, "msg.deepspacedeployer.bank_insufficient_balance");
            return;
        }
        sync(player, bank);
        success(player, "msg.deepspacedeployer.bank_withdraw_ok", got, bank.balanceOf(player));
    }

    private static void withdrawAll(ServerPlayer player, CurrencyBankBlockEntity bank) {
        long balance = bank.balanceOf(player);
        if (balance <= 0L) {
            error(player, "msg.deepspacedeployer.bank_insufficient_balance");
            return;
        }
        long got = bank.withdraw(player, balance);
        if (got <= 0L) {
            error(player, "msg.deepspacedeployer.bank_insufficient_balance");
            return;
        }
        sync(player, bank);
        success(player, "msg.deepspacedeployer.bank_withdraw_ok", got, bank.balanceOf(player));
    }

    // ---------------- 转账 ----------------

    private static void transfer(ServerPlayer player, CurrencyBankBlockEntity bank, CurrencyBankPayload p) {
        String raw = p.target() == null ? "" : p.target().trim();
        if (raw.isEmpty()) {
            error(player, "msg.deepspacedeployer.bank_need_target");
            return;
        }
        long amount = p.amount();
        if (amount <= 0L) {
            error(player, "msg.deepspacedeployer.bank_amount_invalid");
            return;
        }
        UUID target = resolveTarget(player.server, raw);
        if (target == null) {
            error(player, "msg.deepspacedeployer.bank_target_missing", raw);
            return;
        }
        if (target.equals(player.getUUID())) {
            error(player, "msg.deepspacedeployer.bank_self_transfer");
            return;
        }
        if (!bank.transfer(player, target, amount)) {
            error(player, "msg.deepspacedeployer.bank_insufficient_balance");
            return;
        }
        sync(player, bank);
        String label = displayName(player.server, target, raw);
        success(player, "msg.deepspacedeployer.bank_transfer_ok", label, amount, bank.balanceOf(player));
    }

    /** 转账提示里显示对方名字；找不到就显示填的那个字符串。 */
    private static String displayName(MinecraftServer server, UUID target, String fallback) {
        ServerPlayer online = server.getPlayerList().getPlayer(target);
        return online == null ? fallback : online.getGameProfile().getName();
    }

    // ---------------- 工具 ----------------

    /** 存/取后同步：银行状态 + 背包 + 手上的东西。 */
    private static void sync(ServerPlayer player, CurrencyBankBlockEntity bank) {
        bank.sendTo(player);
        player.containerMenu.broadcastChanges();
        player.inventoryMenu.broadcastChanges();
    }

    /** 玩家 8 格内第一台货币银行；找不到返回 null。 */
    private static CurrencyBankBlockEntity findBank(ServerPlayer player) {
        BlockPos center = player.blockPosition();
        int r = 8;
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-r, -r, -r), center.offset(r, r, r))) {
            if (!player.level().getBlockState(pos).is(ModBlocks.CURRENCY_BANK.get())) {
                continue;
            }
            if (player.level().getBlockEntity(pos) instanceof CurrencyBankBlockEntity bank) {
                return bank;
            }
        }
        return null;
    }

    /** 名字 / UUID 字符串 / 登录缓存都能查到。 */
    private static UUID resolveTarget(MinecraftServer server, String name) {
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null) {
            return online.getUUID();
        }
        try {
            return UUID.fromString(name);
        } catch (IllegalArgumentException ignored) {
            // 继续查缓存
        }
        GameProfileCache cache = server.getProfileCache();
        if (cache != null) {
            Optional<GameProfile> profile = cache.get(name);
            if (profile.isPresent()) {
                return profile.get().getId();
            }
        }
        return null;
    }

    private static void success(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable(key, args)
                .withStyle(ChatFormatting.GREEN), false);
    }

    private static void error(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable(key, args)
                .withStyle(ChatFormatting.RED, ChatFormatting.ITALIC), true);
    }

    private CurrencyBankService() {
    }
}
