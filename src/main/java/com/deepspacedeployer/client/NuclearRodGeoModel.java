package com.deepspacedeployer.client;

import com.deepspacedeployer.nuclear.NuclearRodBlockEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.DefaultedBlockGeoModel;

/**
 * 核料棒模型：只用 <b>一份</b> geo（满 15 根的那份），根数靠骨骼显隐控制。
 *
 * <p>为什么不用"每根数一份 geo"：同一个方块挂多份 geo 会被 GeckoLib 加载器坑（崩过），
 * 而且切 blockstate 换模型会闪。这里和油仓管架同一个套路——一份整模型，每帧按
 * {@code count} 藏掉多余的 {@code rodN} 骨骼。</p>
 *
 * <p>注意：构造参数是<b>模型名</b>，不能带 {@code geo/block/} 前缀（会拼成
 * {@code geo/block/geo/block/...} 直接崩）。</p>
 */
public class NuclearRodGeoModel extends DefaultedBlockGeoModel<NuclearRodBlockEntity> {

    /** 骨骼名前缀：geo 里是 {@code rod0} / {@code rod1} / … / {@code rod14}。 */
    public static final String BONE_PREFIX = "rod";

    public NuclearRodGeoModel() {
        super(ResourceLocation.fromNamespaceAndPath("deepspacedeployer", "nuclear_rod_15"));
    }

    @Override
    public ResourceLocation getTextureResource(NuclearRodBlockEntity animatable) {
        return ResourceLocation.fromNamespaceAndPath("deepspacedeployer", "textures/block/nuclear_rod.png");
    }
}
