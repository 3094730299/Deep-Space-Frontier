package com.deepspacedeployer.client;

import com.deepspacedeployer.registry.ModBlocks;
import com.simibubi.create.foundation.block.connected.AllCTTypes;
import com.simibubi.create.foundation.block.connected.CTSpriteShiftEntry;
import com.simibubi.create.foundation.block.connected.CTType;
import com.simibubi.create.foundation.block.connected.ConnectedTextureBehaviour;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

/** 防腐方块的 CT 行为：8 邻居、47 格、只和自己连接。 */
public class AntiCorrosionCtBehaviour extends ConnectedTextureBehaviour {

    @Override
    public CTSpriteShiftEntry getShift(BlockState state, Direction direction, TextureAtlasSprite sprite) {
        return AntiCorrosionCtmClient.shift();
    }

    @Override
    public CTType getDataType(BlockAndTintGetter level, BlockPos pos, BlockState state, Direction direction) {
        return AllCTTypes.OMNIDIRECTIONAL;
    }

    @Override
    public boolean connectsTo(BlockState state, BlockState other, BlockAndTintGetter level,
                              BlockPos pos, BlockPos otherPos, Direction face) {
        return other.is(ModBlocks.ANTI_CORROSION_BLOCK.get());
    }
}
