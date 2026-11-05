package com.deepspacedeployer.nuclear;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;

/** 核料棒：一次放下整堆（最多 16 根），方块状态记录根数。 */
public class NuclearRodItem extends BlockItem {

    public NuclearRodItem(net.minecraft.world.level.block.Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (!level.getBlockState(pos).canBeReplaced(context)) {
            pos = pos.relative(context.getClickedFace());
        }
        int count = Math.min(NuclearRodBlock.MAX_COUNT, context.getItemInHand().getCount());
        if (!level.getBlockState(pos).canBeReplaced(context)) {
            return InteractionResult.FAIL;
        }
        if (!level.isEmptyBlock(pos) && !level.getBlockState(pos).canBeReplaced(context)) {
            return InteractionResult.FAIL;
        }
        if (!level.setBlock(pos, this.getBlock().defaultBlockState()
                .setValue(NuclearRodBlock.COUNT, count), 3)) {
            return InteractionResult.FAIL;
        }
        context.getItemInHand().shrink(count);
        level.playSound(null, pos, this.getBlock().defaultBlockState()
                .getSoundType(level, pos, null).getPlaceSound(), SoundSource.BLOCKS, 1.0F, 1.0F);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
