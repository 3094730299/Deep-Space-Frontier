package com.deepspacedeployer.attachment;

import net.minecraft.nbt.CompoundTag;

/**
 * 一种"配件"（boss 2026-11-07：接点不是方块，是<b>挂在方块身上的部件</b>）。
 *
 * <p>尺寸都是像素（1 格 = 16 像素）：{@code width} 是横截面，{@code inset}/{@code protrude}
 * 分别往方块里凹多少、往外凸多少。凸出来的那点才是玩家能瞄到、能点到的东西 ——
 * 完全陷在方块里的话会被方块面挡住，看不见也点不到。</p>
 */
public enum AttachmentType {

    /** 电线接点：6×6 像素的面板，往里 2 像素、往外 3 像素 */
    WIRE_CONNECTOR("wire_connector", 6.0F, 2.0F, 3.0F);

    public final String id;
    public final float widthPixels;
    public final float insetPixels;
    public final float protrudePixels;

    AttachmentType(String id, float widthPixels, float insetPixels, float protrudePixels) {
        this.id = id;
        this.widthPixels = widthPixels;
        this.insetPixels = insetPixels;
        this.protrudePixels = protrudePixels;
    }

    public static AttachmentType byId(String id) {
        for (AttachmentType type : values()) {
            if (type.id.equals(id)) {
                return type;
            }
        }
        return WIRE_CONNECTOR;
    }

    /** 这个配件能不能挂电线（以后别的部件可能有自己的数据） */
    public boolean hasWires() {
        return this == WIRE_CONNECTOR;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("type", this.id);
        return tag;
    }
}
