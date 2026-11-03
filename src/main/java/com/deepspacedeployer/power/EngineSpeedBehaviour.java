package com.deepspacedeployer.power;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 引擎的转速面板，用 Create 转速控制器同款的 {@link ScrollValueBehaviour}：
 * 空手右键方块 → Create 弹出数值面板，滚轮调 0~256 RPM。
 */
public class EngineSpeedBehaviour extends ScrollValueBehaviour {

    public EngineSpeedBehaviour(SmartBlockEntity blockEntity, ElectricEngineBlockEntity engine) {
        super(Component.translatable("block.deepspacedeployer.electric_engine"),
                blockEntity, new TopPanel());
        between(ElectricEngineBlockEntity.MIN_SPEED, ElectricEngineBlockEntity.MAX_SPEED);
        withFormatter(value -> value + " RPM");
        withCallback(value -> engine.setSpeed(value));
        setValue(engine.speed());
    }

    /** 面板放在方块顶面中心 */
    private static class TopPanel extends ValueBoxTransform {
        @Override
        public Vec3 getLocalOffset(LevelAccessor level, BlockPos pos, BlockState state) {
            // 与碰撞体积同步：顶部低 2 像素
            return new Vec3(0.5D, 14.0D / 16.0D, 0.5D);
        }

        @Override
        public void rotate(LevelAccessor level, BlockPos pos, BlockState state, PoseStack poseStack) {
            // 顶面：把面板向后放倒 90°，让它贴在方块顶面上
            poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
        }
    }
}
