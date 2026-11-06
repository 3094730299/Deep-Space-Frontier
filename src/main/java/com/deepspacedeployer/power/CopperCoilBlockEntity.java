package com.deepspacedeployer.power;

import com.deepspacedeployer.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * 铜线圈方块实体（只为 GeckoLib 渲染存在，没有数据）。
 *
 * <p>转子的转速在外面的发电机上算；这一块单独摆着的时候是静止的。</p>
 */
public class CopperCoilBlockEntity extends BlockEntity implements GeoAnimatable {

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    public CopperCoilBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COPPER_COIL.get(), pos, state);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // 没有动画：静止模型
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    @Override
    public double getTick(Object animatable) {
        return this.level == null ? 0.0D : this.level.getGameTime();
    }
}
