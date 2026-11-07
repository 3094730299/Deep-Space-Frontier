package com.deepspacedeployer.attachment;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

/**
 * 配件的身份：<b>贴在哪个方块的哪一面上</b>。
 *
 * <p>坐标就是宿主方块自己的坐标（不再像上一版那样占旁边一格空气）——
 * 所以一个方块最多 6 个接点，也就是 3 轴都支持。</p>
 */
public record AttachmentKey(BlockPos pos, Direction face) implements Comparable<AttachmentKey> {

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("pos", this.pos.asLong());
        tag.putByte("face", (byte) this.face.ordinal());
        return tag;
    }

    public static AttachmentKey load(CompoundTag tag) {
        return new AttachmentKey(BlockPos.of(tag.getLong("pos")), byOrdinal(tag.getByte("face")));
    }

    private static Direction byOrdinal(byte ordinal) {
        Direction[] values = Direction.values();
        return values[Math.floorMod(ordinal, values.length)];
    }

    /**
     * 一根线由两个接点组成，<b>只让"较小"的那端发起搬运/渲染</b>，
     * 否则两端各做一次（搬两次电、画两遍线）。
     */
    @Override
    public int compareTo(AttachmentKey other) {
        int byPos = Long.compare(this.pos.asLong(), other.pos.asLong());
        return byPos != 0 ? byPos : Integer.compare(this.face.ordinal(), other.face.ordinal());
    }

    @Override
    public String toString() {
        return this.pos.toShortString() + "/" + this.face.getName();
    }
}
