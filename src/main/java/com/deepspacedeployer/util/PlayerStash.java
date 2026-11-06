package com.deepspacedeployer.util;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * 「塞背包，满了吐脚下」—— 全模组统一的给物品规则（跟机械动力的习惯一致）。
 *
 * <p>任何"把东西塞进玩家背包"的操作都要走这里：</p>
 * <ol>
 *   <li>先尝试插进背包（<b>能插多少插多少</b>）</li>
 *   <li>插不下的部分<b>吐到玩家脚下</b>（不是失败、也不会凭空消失）</li>
 * </ol>
 *
 * <p>⚠️ 别直接写 {@code if (!player.getInventory().add(stack)) player.drop(stack, false);}：
 * 背包只差几个空位时 {@code add} 会返回 false，但<b>手上这摞已经被插进去一部分
 * （数量被改小了）</b>，直接 drop 会把剩下的那份丢掉、已经插进去的那部分又还在包里 ——
 * 玩家看到的就是"东西多了一份/少了一份"。这里先 copy 一份去插，剩下的才吐。</p>
 */
public final class PlayerStash {

    private PlayerStash() {
    }

    /**
     * 把 {@code stack} 塞给玩家：能塞的进背包，塞不下的掉脚下。
     *
     * @return 是否<b>全部</b>塞进了背包（有掉落时为 {@code false}，方便调用方打日志）
     */
    public static boolean give(Player player, ItemStack stack) {
        if (stack.isEmpty()) {
            return true;
        }
        ItemStack rest = stack.copy();
        player.getInventory().add(rest);          // 会把 rest 的数量改成"还剩下的"
        if (rest.isEmpty()) {
            return true;
        }
        player.drop(rest, false);                 // false = 不做随机散布，正好吐在脚下
        return false;
    }
}
