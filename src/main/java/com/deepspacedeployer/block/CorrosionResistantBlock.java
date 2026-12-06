package com.deepspacedeployer.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.MapColor;

/**
 * <b>防腐方块</b>（老板 2026-12-06）—— 高腐蚀溶液<b>啃不动</b>它。
 *
 * <p>免疫不是写在这个类里，而是靠数据包标签
 * {@code #deepspacedeployer:corrosion_immune}（见 {@code CorrosiveErosion.CORROSION_IMMUNE}）：
 * {@code data/deepspacedeployer/tags/block/corrosion_immune.json} 里登记了这个方块，
 * 溶蚀系统在"接触面扫描"那一步就会跳过它 —— 所以它既不会被啃出洞，也不会掉耐久。</p>
 *
 * <p>做成独立方块类（而不是直接 {@code new Block}）是为了有个地方写清楚它<b>为什么</b>免疫。
 * 以后要加"耐腐蚀材料"系列（楼梯 / 台阶 / 墙），继承这个类再登记进同一个标签就行。</p>
 */
public class CorrosionResistantBlock extends Block {

    public CorrosionResistantBlock() {
        super(Block.Properties.of()
                .mapColor(MapColor.METAL)
                .strength(5.0F, 12.0F)
                .sound(SoundType.METAL)
                .requiresCorrectToolForDrops());
    }
}
