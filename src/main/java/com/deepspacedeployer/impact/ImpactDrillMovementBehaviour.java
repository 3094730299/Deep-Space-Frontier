package com.deepspacedeployer.impact;

import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.kinetics.base.BlockBreakingMovementBehaviour;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Contraption behaviour: while the motor rides a Create contraption (bearing, piston,
 * carriage) it chews through whatever it is pointed at, like the stock Mechanical Drill.
 * It still needs a drill bit mounted on its face, which is looked up in the contraption's
 * own block map. Sable hooks this same base class for physics structures.
 *
 * <p>Fluid is not consumed in this mode; a moving contraption has no tank to draw from.
 */
public class ImpactDrillMovementBehaviour extends BlockBreakingMovementBehaviour {

    @Override
    public void visitNewPosition(MovementContext context, BlockPos pos) {
        if (!hasBit(context)) {
            context.stall = false;
            return;
        }
        super.visitNewPosition(context, pos);
    }

    private boolean hasBit(MovementContext context) {
        if (!(context.state.getBlock() instanceof ImpactMotorBlock)) {
            return false;
        }
        // On a contraption there is no live block entity, so the mounted bit is read from
        // the snapshot data the motor saved.
        CompoundTag data = context.blockEntityData;
        if (data == null || !data.contains("Bit")) {
            return false;
        }
        ItemStack mounted = ItemStack.parseOptional(context.world.registryAccess(), data.getCompound("Bit"));
        return mounted.getItem() instanceof DrillBitBlockItem;
    }

    @Override
    public boolean isActive(MovementContext context) {
        return super.isActive(context)
                && !VecHelper.isVecPointingTowards(context.relativeMotion,
                        context.state.getValue(ImpactMotorBlock.FACING).getOpposite());
    }

    @Override
    public Vec3 getActiveAreaOffset(MovementContext context) {
        return Vec3.atLowerCornerOf(context.state.getValue(ImpactMotorBlock.FACING).getNormal()).scale(0.65);
    }

    @Override
    public boolean canBreak(Level world, BlockPos breakingPos, BlockState state) {
        return super.canBreak(world, breakingPos, state)
                && !state.getCollisionShape((BlockGetter) world, breakingPos).isEmpty();
    }

    @Override
    public boolean disableBlockEntityRendering() {
        return true;
    }
}
