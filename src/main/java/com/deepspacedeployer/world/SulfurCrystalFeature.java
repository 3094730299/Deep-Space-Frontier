package com.deepspacedeployer.world;

import com.deepspacedeployer.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * 硫磺水晶「菱形晶簇」地物。
 *
 * <p>形状是一个<b>竖直的双锥/菱形</b>（上下尖、中间最宽），由硫磺水晶方块组成；
 * 只替换空气 / 石头 / 深板岩 / 凝灰岩这类地形，碰到水、溶液、矿石就跳过。</p>
 *
 * <p>生成器是纯代码的，不走 NBT 结构：形状完全可控，也少一层解析风险。</p>
 */
public class SulfurCrystalFeature extends Feature<NoneFeatureConfiguration> {

    public SulfurCrystalFeature() {
        super(NoneFeatureConfiguration.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        BlockPos origin = context.origin();

        int half = 3 + random.nextInt(3);          // 半高 3~5 → 总高 7~11
        int radius = 1 + random.nextInt(2);        // 最宽处半径 1~2
        BlockState crystal = ModBlocks.SULFUR_CRYSTAL.get().defaultBlockState();
        int placed = 0;

        for (int dy = -half; dy <= half; dy++) {
            int dist = Math.abs(dy);
            // 菱形轮廓：越靠近两端越细
            int r = radius - (dist * radius) / half;
            if (r < 0) {
                continue;
            }
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) + Math.abs(dz) > r) {
                        continue;              // 横截面也做成菱形
                    }
                    BlockPos pos = origin.offset(dx, dy, dz);
                    if (!level.hasChunkAt(pos)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(pos);
                    if (!canReplace(state)) {
                        continue;
                    }
                    level.setBlock(pos, crystal, 2);
                    placed++;
                }
            }
        }
        // 顶部再抽一根细尖，像水晶柱
        BlockPos tip = origin.above(half);
        for (int i = 0; i < 2 + random.nextInt(3); i++) {
            BlockPos pos = tip.above(i);
            if (level.hasChunkAt(pos) && canReplace(level.getBlockState(pos))) {
                level.setBlock(pos, crystal, 2);
                placed++;
            }
        }
        return placed > 0;
    }

    /** 只允许替换空气与常见地形方块 */
    private static boolean canReplace(BlockState state) {
        if (state.isAir()) {
            return true;
        }
        if (!state.getFluidState().isEmpty()) {
            return false;                          // 水/溶液里不长
        }
        return state.is(BlockTags.STONE_ORE_REPLACEABLES)
                || state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)
                || state.is(net.minecraft.world.level.block.Blocks.TUFF)
                || state.is(ModBlocks.ACID_SEDIMENT.get());
    }
}
