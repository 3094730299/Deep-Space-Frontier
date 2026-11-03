package com.deepspacedeployer.blockentity;

import com.deepspacedeployer.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * 小型油仓方块实体。
 *
 * <p>第一步只做模型渲染；流体仓（64,000 mB）与网络共享在第 2 步补。</p>
 */
public class OilTankBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity
        implements GeoBlockEntity, IFluidHandler {

    /** 单仓容量 64,000 mB（64 桶）。连通网络的总容量见 OilTankNetwork。 */
    public static final int CAPACITY = 64_000;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final FluidTank tank = new FluidTank(CAPACITY);

    /** 拆仓前从网络里抽出来的流体，等 playerDestroy 时塞进掉落物 */
    private FluidStack pendingDrop = FluidStack.EMPTY;

    public FluidStack getPendingDrop() {
        return this.pendingDrop;
    }

    public void setPendingDrop(FluidStack stack) {
        this.pendingDrop = stack == null ? FluidStack.EMPTY : stack;
    }

    public FluidTank getTank() {
        return this.tank;
    }

    public OilTankBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.OIL_TANK.get(), pos, state);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // 静态模型，不需要动画控制器
    }

    /**
     * 那一面要不要显示管道架：只有相邻方块是<b>完整方块</b>（碰撞体积填满那一格）时才显示。
     *
     * <p>半砖、楼梯、栅栏、火把这类「不完整方块」不显示管道架。</p>
     */
    public boolean hasNeighbor(net.minecraft.core.Direction dir) {
        if (this.level == null) {
            return false;
        }
        BlockPos neighborPos = this.worldPosition.relative(dir);
        BlockState neighbor = this.level.getBlockState(neighborPos);
        if (neighbor.isAir()) {
            return false;
        }
        return neighbor.isCollisionShapeFullBlock(this.level, neighborPos);
    }

    /**
     * 相邻方块<b>紧贴油仓的那一面</b>的碰撞箱是否完整。
     *
     * <p>和 {@link #hasNeighbor(Direction)} 的区别：那个要求整格是完整碰撞箱，
     * 半砖 / 楼梯 / 台阶这类"整格不满、但贴着的这一面是满的"方块会被判为没有。
     * 这里改成在该面所在的平面上采样 4×4 个点，全部落在相邻方块的碰撞箱里才算"面完整"。</p>
     */
    public boolean hasFullFace(net.minecraft.core.Direction dir) {
        if (this.level == null) {
            return false;
        }
        BlockPos neighborPos = this.worldPosition.relative(dir);
        BlockState neighbor = this.level.getBlockState(neighborPos);
        if (neighbor.isAir()) {
            return false;
        }
        net.minecraft.world.phys.shapes.VoxelShape shape =
                neighbor.getCollisionShape(this.level, neighborPos);
        if (shape.isEmpty()) {
            return false;
        }
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 4; j++) {
                double a = (i + 0.5D) / 4.0D;
                double b = (j + 0.5D) / 4.0D;
                double x;
                double y;
                double z;
                switch (dir.getAxis()) {
                    case Y -> {
                        x = a;
                        y = dir == net.minecraft.core.Direction.UP ? 0.001D : 0.999D;
                        z = b;
                    }
                    case X -> {
                        x = dir == net.minecraft.core.Direction.EAST ? 0.001D : 0.999D;
                        y = a;
                        z = b;
                    }
                    default -> {
                        x = a;
                        y = b;
                        z = dir == net.minecraft.core.Direction.SOUTH ? 0.001D : 0.999D;
                    }
                }
                if (!covers(shape, x, y, z)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean covers(net.minecraft.world.phys.shapes.VoxelShape shape,
                                  double x, double y, double z) {
        for (net.minecraft.world.phys.AABB box : shape.toAabbs()) {
            if (x >= box.minX && x <= box.maxX
                    && y >= box.minY && y <= box.maxY
                    && z >= box.minZ && z <= box.maxZ) {
                return true;
            }
        }
        return false;
    }

    // ==================== 客户端同步（HUD 要靠它） ====================

    /** 把这一格仓里的流体同步给客户端 */
    private void syncToClient() {
        if (this.level != null && !this.level.isClientSide) {
            this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), 3);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        this.tank.writeToNBT(registries, tag);
        return tag;
    }

    @Override
    public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(net.minecraft.network.Connection connection,
                             net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket packet,
                             HolderLookup.Provider registries) {
        if (packet.getTag() != null) {
            this.tank.readFromNBT(registries, packet.getTag());
        }
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        this.tank.readFromNBT(registries, tag);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        this.tank.writeToNBT(registries, tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.tank.readFromNBT(registries, tag);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    // ==================== 流体接口（代表整片连通网络） ====================

    /** 当前所在的连通网络 */
    public OilTankNetwork network() {
        return OilTankNetwork.of(this);
    }

    @Override
    public int getTanks() {
        return 1;
    }

    @Override
    public FluidStack getFluidInTank(int tank) {
        return network().getFluid();
    }

    @Override
    public int getTankCapacity(int tank) {
        return network().getTotalCapacity();
    }

    @Override
    public boolean isFluidValid(int tank, FluidStack stack) {
        FluidStack current = network().getFluid();
        return current.isEmpty() || FluidStack.isSameFluidSameComponents(current, stack);
    }

    @Override
    public int fill(FluidStack resource, FluidAction action) {
        int filled = network().fill(resource, action.simulate());
        if (filled > 0 && !action.simulate()) {
            setChanged();
            syncToClient();
        }
        return filled;
    }

    @Override
    public FluidStack drain(FluidStack resource, FluidAction action) {
        if (resource.isEmpty()) {
            return FluidStack.EMPTY;
        }
        return drain(resource.getAmount(), action);
    }

    @Override
    public FluidStack drain(int maxDrain, FluidAction action) {
        FluidStack got = network().drain(maxDrain, action.simulate());
        if (!got.isEmpty() && !action.simulate()) {
            setChanged();
            syncToClient();
        }
        return got;
    }

}
