package com.deepspacedeployer.power.wire;

import com.deepspacedeployer.registry.ModItems;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 电线规格（老板 2026-11-07 定）。
 *
 * <table border="1">
 *   <tr><th>档</th><th>最长</th><th>单条传输</th><th>线宽</th></tr>
 *   <tr><td>细电线 {@link #THIN}</td><td>8 格</td><td>2000 FE/t</td><td>1 像素</td></tr>
 *   <tr><td>粗电线 {@link #THICK}</td><td>32 格</td><td>6000 FE/t</td><td>3 像素</td></tr>
 * </table>
 *
 * <p>一个<b>链接</b>的档位由"第二次点击时手上拿的那根线"决定，所以同一对��点可以先用细线、
 * 以后再用粗线升级（{@link WireConnectorBlockEntity#connect} 会把细的换成粗的）。</p>
 */
public enum WireKind {

    THIN("thin", 8.0D, 2000, 1.0F),
    THICK("thick", 32.0D, 6000, 3.0F);

    /** NBT 里存的字符串（别用 ordinal，改顺序会串档） */
    public final String id;
    /** 两个接点之间的最远距离（格，直线距离） */
    public final double maxDistance;
    /** 单条线每 tick 最多搬多少 FE */
    public final int fePerTick;
    /** 渲染线宽（像素，1/16 格） */
    public final float pixels;

    WireKind(String id, double maxDistance, int fePerTick, float pixels) {
        this.id = id;
        this.maxDistance = maxDistance;
        this.fePerTick = fePerTick;
        this.pixels = pixels;
    }

    public static WireKind byId(String id) {
        for (WireKind kind : values()) {
            if (kind.id.equals(id)) {
                return kind;
            }
        }
        return THIN;
    }

    /** 手上这把是不是电线？不是就返回 {@code null}。 */
    @Nullable
    public static WireKind ofItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        if (stack.is(ModItems.THIN_WIRE.get())) {
            return THIN;
        }
        if (stack.is(ModItems.THICK_WIRE.get())) {
            return THICK;
        }
        return null;
    }

    public Component displayName() {
        return Component.translatable("item.deepspacedeployer." + this.id + "_wire");
    }
}
