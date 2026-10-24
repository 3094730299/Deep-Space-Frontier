package com.deepspacedeployer.block;

import com.deepspacedeployer.corrosion.WorldCorrosion;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;

/**
 * 高腐蚀溶液方块（流体方块）。
 *
 * <p>它自己没有任何"伤害/腐蚀"逻辑：腐蚀由
 * {@link WorldCorrosion}（世界方块）和
 * {@link com.deepspacedeployer.corrosion.CorrosiveErosion}（Sable 物理结构，可关）处理。</p>
 *
 * <p>这里只做一件事：<b>把接触面登记给 {@link WorldCorrosion}</b>。三个钩子：</p>
 * <ul>
 *   <li>{@link #onPlace}：液体被放下（倒桶/生成）→ 登记 6 个邻居；</li>
 *   <li>{@link #neighborChanged}：旁边有方块变化（玩家放置/破坏）→ 登记那个方块；</li>
 *   <li>{@link #randomTick}：随机 tick 兜底，把流动过程中新增的接触面陆续登记完。</li>
 * </ul>
 */
public class CorrosiveLiquidBlock extends LiquidBlock {

    public CorrosiveLiquidBlock(FlowingFluid fluid, BlockBehaviour.Properties properties) {
        super(fluid, properties);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide) {
            WorldCorrosion.registerAround(level, pos);
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
                                   BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
        if (!level.isClientSide) {
            WorldCorrosion.register(level, neighborPos);
        }
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        super.randomTick(state, level, pos, random);
        WorldCorrosion.registerAround(level, pos);
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return true;
    }

    /**
     * 客户端表现（老板 2026-10-24 定）：
     * <ul>
     *   <li><b>岩浆的流动音效</b>：偶发播 {@code SoundEvents.LAVA_AMBIENT}（本地播放，不走网络）；</li>
     *   <li><b>气泡粒子</b>：{@code corrosive_bubble}，末尾胀大崩裂（见 CorrosiveBubbleParticle）。</li>
     * </ul>
     */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(50) == 0) {
            level.playLocalSound(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
                    net.minecraft.sounds.SoundEvents.LAVA_AMBIENT,
                    net.minecraft.sounds.SoundSource.BLOCKS,
                    0.35F, 0.75F + random.nextFloat() * 0.3F, false);
        }
        if (random.nextInt(6) == 0) {
            level.addParticle(com.deepspacedeployer.registry.ModParticles.CORROSIVE_BUBBLE.get(),
                    pos.getX() + random.nextDouble(),
                    pos.getY() + 0.9D,
                    pos.getZ() + random.nextDouble(),
                    0.0D, 0.015D, 0.0D);
        }
    }
}
