package com.deepspacedeployer.client;

import com.deepspacedeployer.nuclear.NuclearRodBlock;
import com.deepspacedeployer.nuclear.NuclearRodBlockEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.model.DefaultedBlockGeoModel;

/** 按根数选不同的 geo（1~16 根各一份）。 */
public class NuclearRodGeoModel extends DefaultedBlockGeoModel<NuclearRodBlockEntity> {

    public NuclearRodGeoModel() {
        super(ResourceLocation.fromNamespaceAndPath("deepspacedeployer", "geo/block/nuclear_rod_1"));
    }

    @Override
    public ResourceLocation getModelResource(NuclearRodBlockEntity animatable) {
        BlockState state = animatable.getBlockState();
        int count = state.hasProperty(NuclearRodBlock.COUNT) ? state.getValue(NuclearRodBlock.COUNT) : 1;
        int model = Math.max(1, Math.min(15, count));
        return ResourceLocation.fromNamespaceAndPath("deepspacedeployer", "geo/block/nuclear_rod_" + model);
    }

    @Override
    public ResourceLocation getTextureResource(NuclearRodBlockEntity animatable) {
        return ResourceLocation.fromNamespaceAndPath("deepspacedeployer", "textures/block/nuclear_rod.png");
    }
}
