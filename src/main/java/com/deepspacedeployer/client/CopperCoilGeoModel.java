package com.deepspacedeployer.client;

import com.deepspacedeployer.DeepSpaceDeployer;
import com.deepspacedeployer.power.CopperCoilBlockEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.DefaultedBlockGeoModel;

/**
 * 铜线圈（方块形态）的 GeckoLib 模型。
 *
 * <ul>
 *   <li>{@code geo/block/copper_coil.geo.json}（美术导出，单骨骼 {@code 传动杆}）</li>
 *   <li>{@code textures/block/copper_coil.png}（64×64）</li>
 * </ul>
 */
public class CopperCoilGeoModel extends DefaultedBlockGeoModel<CopperCoilBlockEntity> {

    public CopperCoilGeoModel() {
        super(ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID, "copper_coil"));
    }

    @Override
    public ResourceLocation getTextureResource(CopperCoilBlockEntity animatable) {
        return ResourceLocation.fromNamespaceAndPath(DeepSpaceDeployer.MOD_ID,
                "textures/block/copper_coil.png");
    }
}
