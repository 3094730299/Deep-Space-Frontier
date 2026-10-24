package com.deepspacedeployer.effect;

import com.deepspacedeployer.DeepSpaceDeployer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.EffectCure;

import java.util.Set;

/**
 * 酸蚀（Acid Erosion）—— 玩家泡进高腐蚀溶液后获得的状态，持续 1 分钟。
 *
 * <h2>规则（老板 2026-10-24 定）</h2>
 * <ul>
 *   <li><b>无法用牛奶解除</b>：覆写 {@link #fillEffectCures} 成空集合 ——
 *       原版牛奶走的是 {@code removeEffectsCuredBy(EffectCures.MILK)}，
 *       而效果默认把自己的 cure 集合填成 {@code DEFAULT_CURES}（含 MILK），
 *       我们这边填空就等于"牛奶洗不掉"（<b>不需要 mixin</b>）；</li>
 *   <li><b>类似凋零</b>：每 40 tick（2 秒）造成 {@code 1 + 等级} 点魔法伤害（无视护甲）；</li>
 *   <li><b>类似缓慢</b>：每级 -15% 移动速度（`ADD_MULTIPLIED_TOTAL`，II 级 = -30%）；</li>
 *   <li>来源：<b>进入腐蚀群系 = I 级</b>；<b>浸入腐蚀液 = II 级</b>（生物同样生效）。</li>
 *   <li>颜色 {@code 0x7EBB2A}（腐蚀绿），有粒子、有图标。</li>
 * </ul>
 */
public class AcidErosionEffect extends MobEffect {

    /** 伤害间隔：40 tick = 2 秒（和凋零同节奏） */
    private static final int DAMAGE_INTERVAL = 40;

    /** 每级移动速度 -15%，等效原版缓慢（I 级 -15%，II 级 -30%） */
    private static final double SLOWNESS_PER_LEVEL = -0.15D;

    public AcidErosionEffect() {
        super(MobEffectCategory.HARMFUL, 0x7EBB2A);
        // 等级越高越慢：I 级 -15%，II 级 -30%
        this.addAttributeModifier(Attributes.MOVEMENT_SPEED,
                ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "acid_erosion_speed"),
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL,
                amplifier -> SLOWNESS_PER_LEVEL * (amplifier + 1));
    }

    /** 每 40 tick 结算一次伤害 */
    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return duration % DAMAGE_INTERVAL == 0;
    }

    @Override
    public boolean applyEffectTick(LivingEntity entity, int amplifier) {
        // 类似凋零：无视护甲的魔法伤害，等级越高越疼（I = 1 点，II = 2 点）
        float damage = 1.0F + amplifier;
        if (entity.getHealth() > damage) {
            entity.hurt(entity.damageSources().magic(), damage);
        }
        return true;
    }

    /** 牛奶 / 蜂蜜 / 不死图腾都洗不掉 */
    @Override
    public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {
        // 故意什么都不加
    }
}
