package com.deepspacedeployer.economy;

import com.deepspacedeployer.Company;
import com.deepspacedeployer.blockentity.CurrencyBankBlockEntity;
import com.deepspacedeployer.item.CurrencyItem;
import com.deepspacedeployer.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * 统一支付（<b>P4-1：现金 → 玩家账户</b>，不再有公司维度）。
 *
 * <p>规则：</p>
 * <ol>
 *   <li>先花手里的实体币（六家公司 1:1 等值，随便花哪家的）；</li>
 *   <li>实体币够全款时：按 1 元优先，再 5 → 10 → 20 → 50 → 100 从小到大拿整张；
 *       最后一张超过价格就"打散"，<b>找零只给 1 元券</b>；</li>
 *   <li>实体币不够：先花光手里的实体币，剩下的从<b>玩家账户</b>（{@link PlayerAccounts}）扣；</li>
 *   <li>账户也不够 → 付款失败，手里/账户里的钱一分不动。</li>
 * </ol>
 *
 * <p>以前这里是"实体券 → 公司账户 → 通用账户"三段；公司维度下线之后
 * 后两段其实是一笔钱，所以合成一段，避免"同一笔余额被算两次"导致少付钱。</p>
 */
public final class PaymentService {

    /**
     * @param cashUsed    实际用掉的实体券面值（找零后净值）
     * @param accountUsed 从玩家账户扣的部分
     * @param genericUsed 旧"通用账户"补的部分（现在是 0，只为兼容旧调用点保留字段）
     * @param change      找零的 1 元券数量
     */
    public record Result(long cashUsed, long accountUsed, long genericUsed, long change) {
    }

    private static final CurrencyDenomination[] DENOMINATIONS = CurrencyDenomination.VALUES;

    /** 找零发哪家公司的券（和货币银行取现金同一个发钞方） */
    private static final Company ISSUER = CurrencyBankBlockEntity.CASH_ISSUER;

    private static PlayerAccounts accounts(ServerPlayer player) {
        return PlayerAccounts.get(player.serverLevel());
    }

    private static long balance(ServerPlayer player) {
        return accounts(player).get(player.getUUID());
    }

    /** 实体币 + 玩家账户够不够付全款。 */
    public static boolean canPay(ServerPlayer player, long amount) {
        if (amount <= 0L) {
            return true;
        }
        return cashTotal(player) + balance(player) >= amount;
    }

    /**
     * 付款：实体币 → 玩家账户。
     *
     * @return null = 两边加起来都不够；否则返回支付明细
     */
    public static Result pay(ServerPlayer player, long amount) {
        if (amount <= 0L) {
            return new Result(0L, 0L, 0L, 0L);
        }
        long[] available = cashCounts(player);
        long cashTotal = cashTotal(available);
        long accountBalance = balance(player);

        // 1) 实体券够全款：只用实体券，按 1 元优先 + 打散 + 只找 1 元
        if (cashTotal >= amount) {
            long[] plan = buildCashPlan(available, amount);
            if (plan == null) {
                return null;
            }
            long change = plan[DENOMINATIONS.length];
            for (int i = 0; i < DENOMINATIONS.length; i++) {
                if (plan[i] > 0L && !remove(player, DENOMINATIONS[i], plan[i])) {
                    return null;
                }
            }
            giveCash(player, change);
            player.displayClientMessage(Component.translatable(
                    "msg.deepspacedeployer.cash_paid", amount, change)
                    .withStyle(ChatFormatting.GREEN), true);
            return new Result(amount, 0L, 0L, change);
        }

        // 2) 实体券不够：先花光实体券，剩下的从玩家账户扣
        long remaining = amount - cashTotal;
        if (accountBalance < remaining) {
            return null;
        }
        removeAllCash(player);
        accounts(player).take(player.getUUID(), remaining);
        if (cashTotal > 0L) {
            player.displayClientMessage(Component.translatable(
                    "msg.deepspacedeployer.cash_paid_mixed", cashTotal, remaining)
                    .withStyle(ChatFormatting.GREEN), true);
        }
        return new Result(cashTotal, remaining, 0L, 0L);
    }

    /** 退款：账户部分回账户，实体券部分按 1 元券退。 */
    public static void refund(ServerPlayer player, Result result) {
        if (result == null) {
            return;
        }
        long toAccount = result.accountUsed() + result.genericUsed();
        if (toAccount > 0L) {
            accounts(player).add(player.getUUID(), toAccount);
        }
        if (result.cashUsed() > 0L) {
            giveCash(player, result.cashUsed());
        }
    }

    /** 给实体币（退款/找零用），按 1 元券发；单叠最多 100。 */
    public static void giveCash(ServerPlayer player, long amount) {
        if (amount <= 0L) {
            return;
        }
        Inventory inventory = player.getInventory();
        long left = amount;
        while (left > 0L) {
            int count = (int) Math.min(100L, left);
            ItemStack stack = new ItemStack(ModItems.currencyItem(ISSUER, CurrencyDenomination.ONE), count);
            if (!inventory.add(stack)) {
                player.drop(stack, false);
            }
            left -= count;
        }
    }

    // ---------------- 内部 ----------------

    /**
     * 生成实体券支付计划：1 元优先，再 5/10/20/50/100 从小到大；
     * 最后一张超过价格就找零。返回长度 7：前 6 个是各面额张数，最后一个是找零。
     */
    private static long[] buildCashPlan(long[] available, long amount) {
        long[] plan = new long[DENOMINATIONS.length + 1];
        long need = amount;
        long change = 0L;

        long ones = Math.min(available[0], need);
        plan[0] = ones;
        need -= ones;

        for (int i = 1; i < DENOMINATIONS.length && need > 0L; i++) {
            long value = DENOMINATIONS[i].value();
            while (need > 0L && available[i] > 0L) {
                if (need >= value) {
                    long take = Math.min(available[i], need / value);
                    plan[i] += take;
                    need -= take * value;
                    available[i] -= take;
                } else {
                    plan[i] += 1L;
                    change = value - need;
                    need = 0L;
                }
            }
        }
        if (need > 0L) {
            return null;
        }
        plan[DENOMINATIONS.length] = change;
        return plan;
    }

    private static long cashTotal(ServerPlayer player) {
        return cashTotal(cashCounts(player));
    }

    private static long cashTotal(long[] counts) {
        long total = 0L;
        for (int i = 0; i < counts.length; i++) {
            total += counts[i] * DENOMINATIONS[i].value();
        }
        return total;
    }

    /** 手里所有实体币按面额合计（不再区分公司） */
    private static long[] cashCounts(ServerPlayer player) {
        long[] counts = new long[DENOMINATIONS.length];
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            CurrencyItem currency = ModItems.currencyOf(inventory.getItem(i));
            if (currency == null) {
                continue;
            }
            counts[currency.denomination().ordinal()] += inventory.getItem(i).getCount();
        }
        return counts;
    }

    private static boolean remove(ServerPlayer player, CurrencyDenomination denomination, long count) {
        Inventory inventory = player.getInventory();
        long left = count;
        for (int i = 0; i < inventory.getContainerSize() && left > 0L; i++) {
            ItemStack stack = inventory.getItem(i);
            CurrencyItem currency = ModItems.currencyOf(stack);
            if (currency == null || currency.denomination() != denomination) {
                continue;
            }
            int take = (int) Math.min(left, stack.getCount());
            inventory.removeItem(i, take);
            left -= take;
        }
        return left <= 0L;
    }

    private static void removeAllCash(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (ModItems.currencyOf(stack) != null) {
                inventory.removeItem(i, stack.getCount());
            }
        }
    }

    private PaymentService() {
    }
}
