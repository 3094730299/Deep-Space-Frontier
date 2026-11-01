package com.deepspacedeployer.blockentity;

import com.deepspacedeployer.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 小型油仓的连通网络：面相邻的油仓合并成一片，容量与流体共享。
 *
 * <p>规则（2026-11-01 定）：</p>
 * <ul>
 *   <li>只有 <b>油仓 ↔ 油仓</b> 才连通；旁边是别的方块只在视觉上显示管道架</li>
 *   <li>一片网络<b>最多 20 个仓</b>，超过的部分不算进这一片</li>
 *   <li>每个仓显示的都是「整片网络」的总量与总容量</li>
 * </ul>
 */
public final class OilTankNetwork {

    /** 一片网络最多连多少个仓 */
    public static final int MAX_TANKS = 20;

    private final List<OilTankBlockEntity> tanks;

    private OilTankNetwork(List<OilTankBlockEntity> tanks) {
        this.tanks = tanks;
    }

    /** 从某个仓出发，广度优先收集整片网络（上限 {@link #MAX_TANKS}） */
    public static OilTankNetwork of(OilTankBlockEntity origin) {
        Level level = origin.getLevel();
        List<OilTankBlockEntity> found = new ArrayList<>();
        if (level == null) {
            found.add(origin);
            return new OilTankNetwork(found);
        }
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(origin.getBlockPos());
        seen.add(origin.getBlockPos());
        while (!queue.isEmpty() && found.size() < MAX_TANKS) {
            BlockPos pos = queue.poll();
            if (!level.getBlockState(pos).is(ModBlocks.OIL_TANK.get())) {
                continue;
            }
            if (!(level.getBlockEntity(pos) instanceof OilTankBlockEntity tank)) {
                continue;
            }
            found.add(tank);
            for (Direction dir : Direction.values()) {
                BlockPos next = pos.relative(dir);
                if (seen.add(next) && level.getBlockState(next).is(ModBlocks.OIL_TANK.get())) {
                    queue.add(next);
                }
            }
        }
        if (found.isEmpty()) {
            found.add(origin);
        }
        return new OilTankNetwork(found);
    }

    public List<OilTankBlockEntity> tanks() {
        return this.tanks;
    }

    /** 这一片的总容量（mB） */
    public int getTotalCapacity() {
        return this.tanks.size() * OilTankBlockEntity.CAPACITY;
    }

    /** 这一片当前的总流体量（mB） */
    public int getTotalAmount() {
        int sum = 0;
        for (OilTankBlockEntity t : this.tanks) {
            sum += t.getTank().getFluidAmount();
        }
        return sum;
    }

    /** 这一片里装的是什么流体（空则返回 EMPTY） */
    public FluidStack getFluid() {
        for (OilTankBlockEntity t : this.tanks) {
            FluidStack f = t.getTank().getFluid();
            if (!f.isEmpty()) {
                return f.copyWithAmount(getTotalAmount());
            }
        }
        return FluidStack.EMPTY;
    }

    /** 灌入：依次填进各个仓，返回实际接受量 */
    public int fill(FluidStack resource, boolean simulate) {
        if (resource.isEmpty()) {
            return 0;
        }
        FluidStack existing = getFluid();
        if (!existing.isEmpty() && !FluidStack.isSameFluidSameComponents(existing, resource)) {
            return 0;                       // 不允许混装
        }
        int accepted = 0;
        for (OilTankBlockEntity t : this.tanks) {
            int room = t.getTank().getCapacity() - t.getTank().getFluidAmount();
            if (room <= 0) {
                continue;
            }
            accepted += t.getTank().fill(resource.copyWithAmount(Math.min(room, resource.getAmount() - accepted)),
                    simulate ? net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE
                             : net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
            if (accepted >= resource.getAmount()) {
                break;
            }
        }
        return accepted;
    }

    /** 抽出：依次从各仓抽，返回实际抽出量 */
    public FluidStack drain(int maxDrain, boolean simulate) {
        if (maxDrain <= 0) {
            return FluidStack.EMPTY;
        }
        FluidStack out = FluidStack.EMPTY;
        int remaining = maxDrain;
        for (OilTankBlockEntity t : this.tanks) {
            if (remaining <= 0) {
                break;
            }
            FluidStack got = t.getTank().drain(remaining,
                    simulate ? net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE
                             : net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
            if (!got.isEmpty()) {
                out = got;
                remaining -= got.getAmount();
            }
        }
        return out;
    }

    private OilTankNetwork() {
        this.tanks = List.of();
    }
}
