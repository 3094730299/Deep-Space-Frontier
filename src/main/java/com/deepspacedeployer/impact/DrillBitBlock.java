package com.deepspacedeployer.impact;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import rbasamoyai.createbigcannons.index.CBCEntityTypes;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonProjectileBlockEntity;
import rbasamoyai.createbigcannons.munitions.big_cannon.InertProjectileBlock;

/**
 * The drill bit as a block. Beyond being the item form you mount on a motor, it is a Create
 * Big Cannons munition: CBC handles the loading, firing and block-impact maths, and the
 * ballistics come from {@code data/impact_drill/munition_properties/projectiles/*.json}.
 *
 * <p>The projectile entity is CBC's armour-piercing shot, which is the behaviour the three
 * bit lengths are tuned around: short hits slightly harder than a plain AP round, medium
 * trades muzzle velocity for penetration, and long drops more but punches deepest.
 */
public class DrillBitBlock extends InertProjectileBlock {

    /**
     * Only used when the block is serialised through its codec (data generation); the
     * length is carried by the constructor, so the codec hands back a length-1 default.
     */
    private static final MapCodec<DrillBitBlock> CODEC =
            simpleCodec(properties -> new DrillBitBlock(properties, 1));

    private final int length;

    public DrillBitBlock(BlockBehaviour.Properties properties, int length) {
        super(properties);
        this.length = length;
    }

    @Override
    protected MapCodec<? extends DirectionalBlock> codec() {
        return CODEC;
    }

    /**
     * Bits need their own block entity type: CBC's projectile type only lists CBC's own
     * munitions as valid blocks, and placing a block whose type does not know it throws.
     */
    @Override
    public BlockEntityType<? extends BigCannonProjectileBlockEntity> getBlockEntityType() {
        return ImpactDrillRegistry.DRILL_BIT_BE.get();
    }

    /** Reach in blocks when mounted on a motor, 1 to 3. */
    public int getLength() {
        return length;
    }

    @Override
    public EntityType<? extends AbstractBigCannonProjectile> getAssociatedEntityType() {
        return CBCEntityTypes.AP_SHOT.get();
    }
}
