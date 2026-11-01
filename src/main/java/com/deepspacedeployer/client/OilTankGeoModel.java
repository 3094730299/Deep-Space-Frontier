package com.deepspacedeployer.client;

import com.deepspacedeployer.DeepSpaceDeployer;
import com.deepspacedeployer.blockentity.OilTankBlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.DefaultedBlockGeoModel;

import java.util.LinkedHashMap;
import java.util.Map;

/** 油仓的 GeckoLib 模型（罐体 + 6 个管道架骨骼，是一个整体）。 */
public class OilTankGeoModel extends DefaultedBlockGeoModel<OilTankBlockEntity> {

    /** 骨骼名 → 方向（顺序固定，方便在渲染器里遍历） */
    public static final Map<String, Direction> BONES = new LinkedHashMap<>();

    static {
        BONES.put("管道架_N", Direction.NORTH);
        BONES.put("管道架_S", Direction.SOUTH);
        BONES.put("管道架_E", Direction.EAST);
        BONES.put("管道架_W", Direction.WEST);
        BONES.put("管道架_U", Direction.UP);
        BONES.put("管道架_D", Direction.DOWN);
    }

    public OilTankGeoModel() {
        super(ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "small_oil_tank"));
    }

    /** 用"油仓 + 管架"合成的那张 128 贴图（管架图案放在 geo 期望的 UV 区域） */
    @Override
    public ResourceLocation getTextureResource(OilTankBlockEntity animatable) {
        return ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "textures/block/oil_tank_full.png");
    }
}
