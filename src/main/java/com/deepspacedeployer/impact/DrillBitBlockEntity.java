package com.deepspacedeployer.impact;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonProjectileBlockEntity;

/**
 * Create Big Cannons' projectile block entity, subclassed only so the bits can have their
 * own block entity type. CBC's own type lists just its munitions as valid blocks, and a
 * block entity whose type does not know the block it sits on throws on placement, so bits
 * cannot reuse it.
 */
public class DrillBitBlockEntity extends BigCannonProjectileBlockEntity {

    public DrillBitBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }
}
