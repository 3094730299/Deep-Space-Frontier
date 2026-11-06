package com.deepspacedeployer.blockentity;

import com.deepspacedeployer.util.PlayerStash;
import com.deepspacedeployer.Company;
import com.deepspacedeployer.economy.CurrencyDenomination;
import com.deepspacedeployer.economy.PlayerAccounts;
import com.deepspacedeployer.item.CurrencyItem;
import com.deepspacedeployer.net.BankStatePayload;
import com.deepspacedeployer.registry.ModBlockEntities;
import com.deepspacedeployer.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 深空货币银行方块实体：<b>玩家账户 + 存取/转账</b>（P2 账户制，不再有银行卡）。
 *
 * <p>规则（2026-11-01 重构定稿）：</p>
 * <ul>
 *   <li>余额直接挂在玩家 UUID 上，存在 {@link PlayerAccounts}；银行本身<b>不存钱</b>；</li>
 *   <li>存入：手上/背包里的实体币按面额 1:1 进账户，0% 税；</li>
 *   <li>取出：按 100/50/20/10/5/1 拆开给，背包满就掉在地上（单次最多 {@value #MAX_STACKS} 叠，防卡服）；</li>
 *   <li>转账：账户 → 账户，不经过现金、不收税；</li>
 *   <li>银行是共享方块，谁开界面就操作谁自己的账户。</li>
 * </ul>
 *
 * <p><b>现金槽不在方块实体里</b>：每份菜单各自持有一个 1 格缓冲（{@code CurrencyBankMenu}），
 * 放进去后当 tick 就入账。这样两个玩家同时开同一台银行时，不会出现
 * “先 tick 到的人把别人放的钱收走”的抢钱 bug；方块被拆也不会掉出任何钱。</p>
 *
 * <p>取现金发 {@link #CASH_ISSUER} 那家公司的券：P2 里账户只有一种「信用点」，
 * 六家公司券 1:1 等值；等公司系统合并成一家（后续阶段）时改这一处即可。</p>
 */
public class CurrencyBankBlockEntity extends BlockEntity {

    /** 取现金时发哪家公司的券（占位：账户制下所有公司券等值）。 */
    public static final Company CASH_ISSUER = Company.THRESHOLD;

    /** 一次取现金最多给几叠，防止一次取出巨款卡死服务端。 */
    public static final int MAX_STACKS = 36;

    public CurrencyBankBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CURRENCY_BANK.get(), pos, state);
    }

    private static PlayerAccounts accounts(ServerPlayer player) {
        return PlayerAccounts.get(player.serverLevel());
    }

    /** 玩家当前余额（没有记录 = 0）。 */
    public long balanceOf(ServerPlayer player) {
        return accounts(player).get(player.getUUID());
    }

    // ---------------- 现金 → 账户 ----------------

    /** 把一笔现金面额加进账户（调用方负责把物品从背包/槽里拿掉）。 */
    public long deposit(ServerPlayer player, long value) {
        if (value <= 0L) {
            return 0L;
        }
        accounts(player).add(player.getUUID(), value);
        return value;
    }

    /**
     * 把玩家背包里的所有实体币存进账户（界面「全部存入」）。
     *
     * @return 实际存入金额；背包里没有实体币返回 0
     */
    public long depositInventory(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        long total = 0L;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            long value = cashValue(stack);
            if (value <= 0L) {
                continue;
            }
            total += value;
            inventory.removeItem(i, stack.getCount());
        }
        if (total <= 0L) {
            return 0L;
        }
        return deposit(player, total);
    }

    // ---------------- 账户 → 现金 ----------------

    /**
     * 从账户取现金（按面额拆分，背包满则掉在地上）。
     *
     * @param amount 想取的金额；超过余额时只取余额
     * @return 实际取出的金额；余额为 0 时返回 0
     */
    public long withdraw(ServerPlayer player, long amount) {
        if (amount <= 0L) {
            return 0L;
        }
        PlayerAccounts accounts = accounts(player);
        long give = Math.min(amount, accounts.get(player.getUUID()));
        if (give <= 0L) {
            return 0L;
        }
        List<ItemStack> plan = planCash(give);
        long total = 0L;
        for (ItemStack stack : plan) {
            total += cashValue(stack);
        }
        if (total <= 0L || !accounts.take(player.getUUID(), total)) {
            return 0L;
        }
        for (ItemStack stack : plan) {
            PlayerStash.give(player, stack);      // 塞背包，满了吐脚下
        }
        return total;
    }

    /** 按 100 → 1 贪心拆面额；最多 {@link #MAX_STACKS} 叠，一叠最多 100 张。 */
    private static List<ItemStack> planCash(long amount) {
        List<ItemStack> out = new ArrayList<>();
        long left = amount;
        CurrencyDenomination[] values = CurrencyDenomination.VALUES;
        for (int i = values.length - 1; i >= 0 && left > 0L && out.size() < MAX_STACKS; i--) {
            int value = values[i].value();
            long count = left / value;
            while (count > 0L && out.size() < MAX_STACKS) {
                int stackSize = (int) Math.min(100L, count);
                out.add(ModItems.currencyStack(CASH_ISSUER, values[i], stackSize));
                left -= (long) stackSize * value;
                count -= stackSize;
            }
        }
        return out;
    }

    // ---------------- 转账 ----------------

    /** 账户 → 账户；余额不足或转给自己返回 false，余额不做任何变化。 */
    public boolean transfer(ServerPlayer from, UUID target, long amount) {
        return accounts(from).transfer(from.getUUID(), target, amount);
    }

    // ---------------- 状态 / 可用性 ----------------

    /** 把余额推给某个玩家（打开界面时 / 余额变化时）。 */
    public void sendTo(ServerPlayer player) {
        if (this.level == null || this.level.isClientSide) {
            return;
        }
        PacketDistributor.sendToPlayer(player, new BankStatePayload(balanceOf(player)));
    }

    /** 界面还开着的距离检查（4 格内、方块还在）。 */
    public boolean stillValidFor(Player player) {
        return this.level != null
                && this.level.getBlockEntity(this.worldPosition) == this
                && player.distanceToSqr(this.worldPosition.getX() + 0.5D,
                this.worldPosition.getY() + 0.5D, this.worldPosition.getZ() + 0.5D) <= 64.0D;
    }

    /** 一叠实体币值多少钱（不是实体币返回 0）。 */
    public static long cashValue(ItemStack stack) {
        CurrencyItem currency = ModItems.currencyOf(stack);
        return currency == null ? 0L : (long) currency.value() * stack.getCount();
    }

    /**
     * 取现金的拆分说明（{@code /dsd selftest} 用，也方便对账）：
     * {@code 1234 → 12×100 + 1×20 + 1×10 + 4×1}（这里只算理想拆分，
     * 实际单次最多 {@link #MAX_STACKS} 叠）。
     */
    public static String describeCash(long amount) {
        if (amount <= 0L) {
            return "0";
        }
        StringBuilder out = new StringBuilder();
        long left = amount;
        CurrencyDenomination[] values = CurrencyDenomination.VALUES;
        for (int i = values.length - 1; i >= 0 && left > 0L; i--) {
            int value = values[i].value();
            long count = left / value;
            if (count <= 0L) {
                continue;
            }
            if (out.length() > 0) {
                out.append(" + ");
            }
            out.append(count).append('×').append(value);
            left -= count * value;
        }
        return out.length() == 0 ? "0" : out.toString();
    }
}
