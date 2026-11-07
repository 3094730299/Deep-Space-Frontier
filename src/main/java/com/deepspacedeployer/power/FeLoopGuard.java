package com.deepspacedeployer.power;

import com.simibubi.create.content.kinetics.KineticNetwork;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * 「电 → 转 → 电」这条路的<b>结构性</b>断路闸 —— 不靠数值算平衡，靠规则直接掐死。
 *
 * <p>为什么不能只靠数值：只要"每 SU/RPM 换到多少 FE"比<b>场上任何一个</b>电马达便宜，
 * 就有人能凑出永动。我们只能管住自己的两个方块，管不住别的模组的马达（CC&amp;A 自己那对
 * 马达 + 交流发电机就是 9 倍永动，同样的道理）。所以换成两条**与数值无关**的规则：</p>
 *
 * <ol>
 *   <li><b>{@link #drivenByElectricMotor}</b>：这个动能网络的<b>源头</b>里有"吃电的方块"
 *       （判据：源头方块自己挂着 FE 能力）→ {@link GeneratorBlockEntity} <b>一度电都不发</b>。
 *       判据只认能力、不认模组，所以任何模组的电马达都会被认出来。</li>
 *   <li><b>{@link #hasElectricGenerator}</b>：这个网络的<b>成员</b>里有"往外吐 FE 的方块"
 *       （判据：成员的 FE 能力 {@code canExtract()}）→ {@link ElectricEngineBlockEntity}
 *       <b>直接停转、也不吃电</b>。这样"我们的马达去带别人的发电机"这条路也堵上了。</li>
 * </ol>
 *
 * <p>两条规则都不看具体数值：哪怕哪天把发电机调得比 CC&amp;A 还强，或者装了某个数学很离谱的
 * 马达模组，只要能转电的方块挂在电驱动的轴上，就没有收益。</p>
 *
 * <p>⚠️ 判据的副作用（已知、可接受）：</p>
 * <ul>
 *   <li>风车 / 水车 / 蒸汽机 / 创造马达都<b>没有</b> FE 能力 → 正常发电（本来就是它该吃的动能）</li>
 *   <li>别的模组如果有"吃转速又自带 FE 缓冲、还能被抽"的方块，会误判成电马达 → 那条轴不发电</li>
 * </ul>
 */
public final class FeLoopGuard {

    private FeLoopGuard() {
    }

    /**
     * 这个动能网络的源头里，有没有"吃电的方块"（电马达）。
     *
     * <p>判据：源头方块自己挂着 NeoForge 的 FE 能力（{@code Capabilities.EnergyStorage.BLOCK}）。
     * 我们自己的发动机、CC&amp;A 的电动马达都会被认出来；风车/水车/蒸汽机/创造马达不会。</p>
     */
    public static boolean drivenByElectricMotor(KineticBlockEntity be) {
        KineticNetwork network = networkOf(be);
        if (network == null) {
            return false;
        }
        for (KineticBlockEntity source : network.sources.keySet()) {
            if (source == be) {
                continue;
            }
            IEnergyStorage storage = feStorage(be.getLevel(), source.getBlockPos());
            if (storage != null) {
                return true;
            }
        }
        return false;
    }

    /** 网络要在服务端才算得出来（客户端没有 {@code KineticNetwork} 对象）。 */
    private static KineticNetwork networkOf(KineticBlockEntity be) {
        Level level = be.getLevel();
        if (level == null || level.isClientSide || !be.hasNetwork()) {
            return null;
        }
        try {
            return be.getOrCreateNetwork();
        } catch (Throwable ignored) {
            return null;                    // Create 版本差异兜底：查不到就当成"没有"
        }
    }

    /** 查这个位置的 FE 能力（{@code side == null}：问"这块方块是不是通电的"）。 */
    private static IEnergyStorage feStorage(Level level, BlockPos pos) {
        if (level == null || !level.isLoaded(pos)) {
            return null;
        }
        return level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, null);
    }
}
