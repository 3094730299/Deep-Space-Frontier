package com.deepspacedeployer.power;

import net.minecraft.core.Direction;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * "这块方块自己就是一块电池"的通用访问面。
 *
 * <p>发动机（只吃电）和蓄电池（又吃又放）的储能量实现方式一样，Mekanism 的桥接层
 * （{@link MekEnergyCompat}）就只认这一个接口，不用每个方块各抄一份 Handler。</p>
 *
 * <p>接口本身继承 {@link IEnergyStorage}：NeoForge 的 FE 能力、CC&A 的电线都直接查这张表。</p>
 */
public interface EnergyBlockAccess extends IEnergyStorage {

    /**
     * 这一面要不要对外暴露能量。
     *
     * <p>{@code side == null} 表示查询方没说是哪一面（有些机器/管道就是这么查的），
     * 这时候一律给。</p>
     */
    boolean exposesEnergyTo(Direction side);

    /** Mekanism 的 {@code setEnergy} 用：直接改存量，实现方自己夹到 0..容量。 */
    void setEnergyDirect(long value);
}
