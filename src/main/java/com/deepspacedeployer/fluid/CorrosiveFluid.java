package com.deepspacedeployer.fluid;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.material.FluidState;

/**
 * 高腐蚀溶液的小工具（流体本体直接用 NeoForge 的 {@code BaseFlowingFluid.Source/Flowing}）。
 *
 * <p><b>流动性：水和岩浆之间</b>（老板 2026-10-24 定）——</p>
 * <ul>
 *   <li>水：slopeFindDistance 4 / levelDecreasePerBlock 1 / tickRate 5；</li>
 *   <li>岩浆：slopeFindDistance 2 / levelDecreasePerBlock 2 / tickRate 30；</li>
 *   <li>腐蚀液取中间：<b>3 / 2 / 10</b>（见 {@link ModFluids#properties()}）。</li>
 * </ul>
 *
 * <p>⚠️ 2026-10-24 翻车记录：本文件原来自己写了 {@code extends BaseFlowingFluid.Flowing}
 * 的子类，并在 {@code createFluidStateDefinition} 里再 {@code builder.add(LEVEL)} 一次 ——
 * NeoForge 的 {@code BaseFlowingFluid.Flowing} <b>已经加过 LEVEL</b>，
 * 于是注册时抛 {@code IllegalArgumentException: [unregistered] has duplicate property: level}，
 * 整个 deepspacedeployer 变成 broken mod state，连带 FTB Quests 的资源重载崩掉。
 * <b>结论：不要自己写这两个子类，直接用基类。</b></p>
 */
public final class CorrosiveFluid {

    /**
     * 这个位置算不算"腐蚀液"。
     *
     * <p>老板 2026-10-24：<b>腐蚀群系里的普通水也算</b> —— 这样不用在世界里生成我们的流体，
     * 群系的海水天然就继承了溶液的全部特性（溶蚀方块、销毁掉落物、玩家泡进去中酸蚀）。</p>
     */
    public static boolean isCorrosive(BlockGetter level, BlockPos pos) {
        FluidState state = level.getFluidState(pos);       // 走 mixin，含水方块也能识别
        if (isCorrosive(state)) {
            return true;
        }
        if (!state.is(net.minecraft.tags.FluidTags.WATER)) {
            return false;
        }
        return level instanceof net.minecraft.world.level.LevelReader reader
                && reader.getBiome(pos).is(com.deepspacedeployer.world.ModBiomes.CORROSION_WASTES);
    }

    /** 腐蚀液的"源"状态（含 LAVEL=8），给含水方块读取用 */
    public static FluidState sourceState() {
        return ModFluids.CORROSIVE_STILL.get().defaultFluidState();
    }

    /**
     * 周围 6 格有没有腐蚀液（<b>不递归走 Level.getFluidState</b>：
     * 直接用方块状态自带的流体状态，避免和 mixin 互相调用）。
     */
    public static boolean hasCorrosiveNeighbor(net.minecraft.world.level.BlockGetter level, BlockPos pos) {
        for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) {
            FluidState fluid = level.getBlockState(pos.relative(dir)).getFluidState();
            if (fluid.getType().isSame(ModFluids.CORROSIVE_STILL.get())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 这一格是否"被腐蚀液包住"：6 面里至少 {@code min} 面是腐蚀液。
     *
     * <p>客户端没有同步数据，只能靠邻居猜；用"被包住"当判据可以避免把
     * <b>池子边上装普通水的含水方块</b>误画成腐蚀液。</p>
     */
    public static boolean enclosedBy(BlockGetter level, BlockPos pos, int min) {
        int count = 0;
        for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) {
            FluidState fluid = level.getBlockState(pos.relative(dir)).getFluidState();
            if (fluid.getType().isSame(ModFluids.CORROSIVE_STILL.get())) {
                count++;
            }
        }
        return count >= min;
    }

    /** 工具：这个流体状态是不是本模组的腐蚀液 */
    public static boolean isCorrosive(FluidState state) {
        return state.getType().isSame(ModFluids.CORROSIVE_STILL.get());
    }

    private CorrosiveFluid() {
    }
}
