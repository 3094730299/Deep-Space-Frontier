package com.deepspacedeployer.economy;

import com.deepspacedeployer.Company;
import com.deepspacedeployer.Config;
import com.deepspacedeployer.DeepSpaceDeployer;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 账户余额（<b>P4-1 起是「玩家账户」的门面</b>）。
 *
 * <p>以前这里是"账户 UUID × 7 个币种一个余额"（6 家公司 + 通用）。经济重构之后
 * 只剩一种「信用点」，真正的账本在 {@link PlayerAccounts}（按玩家 UUID 记一个 long）。
 * 为了让商店 / 工厂核心 / 寄售市场 / 通用终端这些老调用点不用一次性全改，
 * 这个类保留了原来的 7 槽 API，但<b>所有槽位都指向同一个余额</b>：</p>
 * <ul>
 *   <li>{@link #balance} / {@link #generic} / {@link #total} / {@link #totalAssets} 都返回同一个数；</li>
 *   <li>{@link #add} / {@link #addGeneric} 都是"给这个账户加/减钱"；</li>
 *   <li>{@link #snapshot} 把钱放在"通用"槽，其余槽为 0（旧界面不会重复显示 7 份）；</li>
 *   <li>公司维度已经是纯装饰，等 P4-2 删卡时再把这些 API 一并清掉。</li>
 * </ul>
 *
 * <p><b>一次性迁移</b>：老存档的 {@code deepspacedeployer_funds.dat} 里每个账户 7 个槽位的余额，
 * 会在第一次读的时候<b>求和</b>加进同 UUID 的玩家账户，然后在 tag 里记
 * {@code MigratedToPlayerAccounts}，之后不再重复加。同一个 UUID 的旧钱和 P2/P3 期间
 * 新赚的钱会合并（这就是我们要的效果，免得老板测试的钱蒸发）。</p>
 */
public class CompanyFunds extends SavedData {

    public static final String FILE_NAME = "deepspacedeployer_funds";

    /** 通用货币的槽位号（= 六家公司之后的那一格）；门面模式下所有钱都算在它头上 */
    public static final int GENERIC_SLOT = Company.COUNT;

    /** 槽位总数 = 6 家公司 + 1 通用（仅为兼容旧界面保留） */
    public static final int SLOT_COUNT = Company.COUNT + 1;

    private static final String KEY_PLAYERS = "Players";
    private static final String KEY_GENERIC = "general";
    private static final String KEY_MIGRATED = "MigratedToPlayerAccounts";

    /** 旧存档里的 7 槽数据：只在迁移时用一次 */
    private final Map<UUID, long[]> legacy = new HashMap<>();

    /** 是否已经迁移过（新世界 = 直接算迁移过） */
    private boolean migrated = true;

    private MinecraftServer server;

    public static CompanyFunds get(MinecraftServer server) {
        CompanyFunds data = server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(CompanyFunds::new, CompanyFunds::load, null),
                FILE_NAME);
        data.attach(server);
        return data;
    }

    /** 挂上服务器；顺带做一次旧数据迁移（只会真的做一次）。 */
    private void attach(MinecraftServer server) {
        this.server = server;
        if (this.migrated || this.legacy.isEmpty()) {
            this.migrated = true;
            return;
        }
        this.migrated = true;
        PlayerAccounts accounts = accounts();
        if (accounts == null) {
            return;
        }
        int moved = 0;
        for (Map.Entry<UUID, long[]> entry : this.legacy.entrySet()) {
            long sum = 0L;
            for (long value : entry.getValue()) {
                sum += Math.max(0L, value);
            }
            if (sum > 0L) {
                accounts.add(entry.getKey(), sum);
                moved++;
            }
        }
        this.legacy.clear();
        setDirty();
        DeepSpaceDeployer.LOGGER.info("[经济] 旧公司账户 → 玩家账户一次性迁移：{} 个账户", moved);
    }

    private PlayerAccounts accounts() {
        return this.server == null ? null : PlayerAccounts.get(this.server.overworld());
    }

    // ---------------- 存档 ----------------

    public static CompanyFunds load(CompoundTag tag, HolderLookup.Provider registries) {
        CompanyFunds data = new CompanyFunds();
        data.migrated = tag.getBoolean(KEY_MIGRATED);
        CompoundTag players = tag.getCompound(KEY_PLAYERS);
        for (String key : players.getAllKeys()) {
            try {
                UUID uuid = UUID.fromString(key);
                long[] values = new long[SLOT_COUNT];
                CompoundTag entry = players.getCompound(key);
                for (Company company : Company.VALUES) {
                    values[company.ordinal()] = Math.max(0L, entry.getLong(company.id()));
                }
                values[GENERIC_SLOT] = Math.max(0L, entry.getLong(KEY_GENERIC));
                data.legacy.put(uuid, values);
            } catch (IllegalArgumentException ignored) {
                // 坏掉的键直接跳过
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putBoolean(KEY_MIGRATED, this.migrated);
        // 还没迁移就先把旧数据原样写回去，别在迁移之前把账本弄丢
        if (!this.migrated && !this.legacy.isEmpty()) {
            CompoundTag players = new CompoundTag();
            for (Map.Entry<UUID, long[]> entry : this.legacy.entrySet()) {
                CompoundTag row = new CompoundTag();
                for (Company company : Company.VALUES) {
                    long value = entry.getValue()[company.ordinal()];
                    if (value != 0L) {
                        row.putLong(company.id(), value);
                    }
                }
                long generic = entry.getValue()[GENERIC_SLOT];
                if (generic != 0L) {
                    row.putLong(KEY_GENERIC, generic);
                }
                players.put(entry.getKey().toString(), row);
            }
            tag.put(KEY_PLAYERS, players);
        }
        return tag;
    }

    // ---------------- 读 ----------------

    private long owned(UUID account) {
        PlayerAccounts accounts = accounts();
        return account == null || accounts == null ? 0L : accounts.get(account);
    }

    /** 某个账户的余额（公司维度已废弃，参数只是为了兼容调用点） */
    public long balance(UUID account, Company company) {
        return owned(account);
    }

    /** 某个账户的余额（旧"通用货币"槽，现在就是全部余额） */
    public long generic(UUID account) {
        return owned(account);
    }

    /** 按槽位取余额（0~5 = 公司，6 = 通用）；现在都返回同一个数 */
    public long balanceSlot(UUID account, int slot) {
        if (slot < 0 || slot >= SLOT_COUNT) {
            return 0L;
        }
        return owned(account);
    }

    /**
     * 7 个槽位的快照（给旧界面用）：<b>钱全部放在"通用"槽</b>，其它槽 0。
     *
     * <p>这样"求和 / 显示总资产"的界面不会把钱重复算 7 遍。</p>
     */
    public long[] snapshot(UUID account) {
        long[] values = new long[SLOT_COUNT];
        values[GENERIC_SLOT] = owned(account);
        return values;
    }

    /** 账户总余额（不再按税率折算） */
    public long total(UUID account) {
        return owned(account);
    }

    /** 总资产：单一余额，不打折（旧的"公司币 70% 折算"已经随多币种一起下线） */
    public long totalAssets(UUID account) {
        return owned(account);
    }

    /** 保留常量：旧界面/文档还在引用它 */
    public static final int TAX_COMPANY_TO_GENERIC = 0;

    // ---------------- 写 ----------------

    public long add(UUID account, Company company, long delta) {
        return addSlot(account, company.ordinal(), delta);
    }

    public long addGeneric(UUID account, long delta) {
        return addSlot(account, GENERIC_SLOT, delta);
    }

    /**
     * 加减余额（不会低于 0）；返回操作后的余额。
     *
     * <p>和旧实现的差别：以前扣多了会"夹到 0"，现在扣不动就<b>原样不动</b>
     * （{@link PlayerAccounts#add} 的语义更安全，调用方本来就会先查余额）。</p>
     */
    public long addSlot(UUID account, int slot, long delta) {
        if (account == null || slot < 0 || slot >= SLOT_COUNT || delta == 0L) {
            return owned(account);
        }
        PlayerAccounts accounts = accounts();
        if (accounts == null) {
            return 0L;
        }
        accounts.add(account, delta);
        return accounts.get(account);
    }

    /** 这个账户是不是一分钱都没有（卡的空卡判定用得到） */
    public boolean isEmpty(UUID account) {
        return owned(account) == 0L;
    }

    /** 清空某个账户（挂失用） */
    public void wipe(UUID account) {
        PlayerAccounts accounts = accounts();
        if (account != null && accounts != null) {
            accounts.set(account, 0L);
        }
    }

    /** 声望换算用的"累计消费"仍然记在 {@link ReputationData} 里，这里只放余额 */
    public static int reputationDivisor() {
        return Math.max(1, Config.REPUTATION_PER_1000_SPENT.get());
    }

    /** 迁移用的旧数据条目数（自检/日志用） */
    public int legacyEntries() {
        return this.legacy.size();
    }

    /** 迁移过没有（自检/日志用） */
    public boolean migrated() {
        return this.migrated;
    }

    /** 列出所有旧数据里的账户（自检/日志用，只读） */
    public Map<UUID, long[]> legacySnapshot() {
        return Map.copyOf(this.legacy);
    }

}
