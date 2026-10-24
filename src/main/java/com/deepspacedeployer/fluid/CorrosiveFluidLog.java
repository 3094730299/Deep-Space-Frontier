package com.deepspacedeployer.fluid;

import com.deepspacedeployer.DeepSpaceDeployer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashSet;
import java.util.Set;

/**
 * 「哪一格里的不完全方块装的是<b>腐蚀液</b>（而不是水）」的记录表。
 *
 * <p>原版含水（waterlogged）只存一个 boolean，语义上等于水，记不住"装的是哪种流体"。
 * 所以这里额外存一份位置集合：服务端为真值，客户端用"邻居启发式"近似（见 mixin）。</p>
 */
public final class CorrosiveFluidLog extends SavedData {

    public static final String FILE_NAME = "deepspacedeployer_fluidlog";

    private final Set<Long> positions = new HashSet<>();

    public static CorrosiveFluidLog get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(CorrosiveFluidLog::new, CorrosiveFluidLog::load, null),
                FILE_NAME);
    }

    public static CorrosiveFluidLog load(CompoundTag tag, HolderLookup.Provider registries) {
        CorrosiveFluidLog log = new CorrosiveFluidLog();
        long[] raw = tag.getLongArray("Positions");
        for (long value : raw) {
            log.positions.add(value);
        }
        return log;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        long[] raw = new long[positions.size()];
        int i = 0;
        for (Long value : positions) {
            raw[i++] = value;
        }
        tag.put("Positions", new LongArrayTag(raw));
        return tag;
    }

    public boolean contains(BlockPos pos) {
        return positions.contains(pos.asLong());
    }

    public void mark(BlockPos pos) {
        if (positions.add(pos.asLong())) {
            setDirty();
            DeepSpaceDeployer.LOGGER.debug("[腐蚀] 记录含水腐蚀液：{}", pos);
        }
    }

    public void clear(BlockPos pos) {
        if (positions.remove(pos.asLong())) {
            setDirty();
        }
    }

    public int size() {
        return positions.size();
    }
}
