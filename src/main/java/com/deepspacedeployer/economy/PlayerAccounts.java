package com.deepspacedeployer.economy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 玩家账户：余额直接挂在玩家 UUID 上（<b>没有银行卡这一层</b>）。
 *
 * <p>2026-11-01 重构：银行卡体系整个删除，余额改由本表维护。规则：</p>
 * <ul>
 *   <li>键 = 玩家 UUID（改名不影响）</li>
 *   <li>初始余额 = 0</li>
 *   <li>只认一个货币种类（信用点），需要多币种时把 {@code long} 换成 {@code long[]}</li>
 * </ul>
 *
 * <p>存档文件：{@code <world>/data/deepspacedeployer_accounts.dat}</p>
 */
public class PlayerAccounts extends SavedData {

    public static final String FILE_NAME = "deepspacedeployer_accounts";

    /** playerId → 余额 */
    private final Map<UUID, Long> balances = new HashMap<>();

    public PlayerAccounts() {
    }

    // ==================== 存档 ====================

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Map.Entry<UUID, Long> e : this.balances.entrySet()) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Id", e.getKey());
            entry.putLong("Balance", e.getValue());
            list.add(entry);
        }
        tag.put("Accounts", list);
        return tag;
    }

    public static PlayerAccounts load(CompoundTag tag, HolderLookup.Provider registries) {
        PlayerAccounts data = new PlayerAccounts();
        ListTag list = tag.getList("Accounts", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (entry.hasUUID("Id")) {
                data.balances.put(entry.getUUID("Id"), entry.getLong("Balance"));
            }
        }
        return data;
    }

    /** 取（或创建）某个世界的账户表 */
    public static PlayerAccounts get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage()
                .computeIfAbsent(new SavedData.Factory<>(PlayerAccounts::new, PlayerAccounts::load), FILE_NAME);
    }

    // ==================== 读写 ====================

    /** 查余额（没有记录 = 0） */
    public long get(UUID player) {
        return this.balances.getOrDefault(player, 0L);
    }

    public boolean has(UUID player, long amount) {
        return get(player) >= amount;
    }

    /** 直接设置余额（负数按 0 处理） */
    public void set(UUID player, long amount) {
        this.balances.put(player, Math.max(0L, amount));
        this.setDirty();
    }

    /** 加钱（delta 为负则是扣钱），余额不足返回 false 且不改动 */
    public boolean add(UUID player, long delta) {
        long now = get(player);
        long next = now + delta;
        if (next < 0) {
            return false;
        }
        this.balances.put(player, next);
        this.setDirty();
        return true;
    }

    /** 扣钱，余额不足返回 false */
    public boolean take(UUID player, long amount) {
        if (amount <= 0) {
            return true;
        }
        return add(player, -amount);
    }

    /** 转账：从 from 扣、给 to 加；余额不足不产生任何变化 */
    public boolean transfer(UUID from, UUID to, long amount) {
        if (amount <= 0 || from.equals(to)) {
            return false;
        }
        if (!has(from, amount)) {
            return false;
        }
        add(from, -amount);
        add(to, amount);
        return true;
    }

    /** 所有玩家的账户（调试/统计用） */
    public Map<UUID, Long> snapshot() {
        return Map.copyOf(this.balances);
    }
}
