package com.deepspacedeployer.client;

import com.deepspacedeployer.power.ElectricEngineBlock;
import com.deepspacedeployer.power.ElectricEngineBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

import java.lang.reflect.Method;

/**
 * 基础电力发动机渲染器。
 *
 * <p>传动杆骨骼的角度<b>直接借 Create 的算法</b>（{@code KineticBlockEntityRenderer.getAngleForBe}），
 * 这样和任意机械动力传动杆<b>严格同相位</b>，而不是各算各的（之前用 gameTime 算会慢慢漂）。
 * 用反射调用是因为 Create 各版本方法签名不一样，编译期不绑定；找不到就退回本地公式。</p>
 */
public class ElectricEngineRenderer extends GeoBlockRenderer<ElectricEngineBlockEntity> {

    private static final String SHAFT_BONE = "传动杆";

    private static Method angleMethod;
    /** 调试：每秒打一条角度日志（找到原因后删掉） */
    private static final boolean DEBUG_ANGLE = true;
    private static long lastLogTick = -100L;
    private static boolean angleLookupDone;
    private static Method offsetMethod;
    private static boolean offsetLookupDone;

    public ElectricEngineRenderer() {
        super(new ElectricEngineGeoModel());
    }

    @Override
    public void render(ElectricEngineBlockEntity animatable, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        BakedGeoModel baked = this.getGeoModel().getBakedModel(
                this.getGeoModel().getModelResource(animatable));
        if (baked != null) {
            // 引擎杆「同轴同转」：把朝向带来的符号再乘回去，两个朝向看起来旋向一致；
            // （Create 传动杆那边「同轴反转」由 getGeneratedSpeed 的符号负责，不动它）
            float radians = -createAngle(animatable) * animatable.spinSign();
            for (GeoBone bone : baked.topLevelBones()) {
                spin(bone, radians);
            }
        }
        super.render(animatable, partialTick, poseStack, bufferSource, packedLight, packedOverlay);
    }

    private void spin(GeoBone bone, float radians) {
        if (SHAFT_BONE.equals(bone.getName())) {
            bone.setRotZ(radians);
        }
        for (GeoBone child : bone.getChildBones()) {
            spin(child, radians);
        }
    }

    // ---------------- 借 Create 的角度 ----------------

    private static float createAngle(ElectricEngineBlockEntity be) {
        if (!angleLookupDone) {
            angleLookupDone = true;
            try {
                Class<?> renderer = Class.forName(
                        "com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer");
                for (Method m : renderer.getDeclaredMethods()) {
                    if (m.getName().equals("getAngleForBe")) {
                        m.setAccessible(true);
                        angleMethod = m;
                        break;
                    }
                }
            } catch (Throwable ignored) {
                // 没有这个方法就用本地公式
            }
        }
        if (angleMethod != null) {
            try {
                Class<?>[] types = angleMethod.getParameterTypes();
                Object[] args = new Object[types.length];
                for (int i = 0; i < types.length; i++) {
                    Class<?> t = types[i];
                    if (t.isInstance(be)) {
                        args[i] = be;
                    } else if (t == net.minecraft.core.BlockPos.class) {
                        args[i] = be.getBlockPos();
                    } else if (t == Direction.Axis.class) {
                        args[i] = axis(be);
                    } else if (t == Direction.class) {
                        args[i] = facing(be);
                    } else if (t == float.class) {
                        args[i] = 0F;
                    } else if (t == double.class) {
                        args[i] = 0.0D;
                    } else if (t == boolean.class) {
                        args[i] = false;
                    } else if (t == int.class) {
                        args[i] = 0;
                    } else if (t == long.class) {
                        args[i] = 0L;
                    } else {
                        return fallback(be);
                    }
                }
                Object result = angleMethod.invoke(null, args);
                if (result instanceof Number number) {
                    return number.floatValue() + angleOffset(be);
                }
            } catch (Throwable ignored) {
                // 反射失败就用本地公式
            }
        }
        return fallback(be);
    }


    /**
     * Create 渲染传动杆时还会再加一个「轴向基准角」
     * {@code getRotationAngleOffset(Direction.Axis)}；不加就会和旁边的轴差一个固定相位。
     */
    private static float angleOffset(ElectricEngineBlockEntity be) {
        if (!offsetLookupDone) {
            offsetLookupDone = true;
            Class<?> type = be.getClass();
            while (type != null && offsetMethod == null) {
                for (Method m : type.getDeclaredMethods()) {
                    if (m.getName().equals("getRotationAngleOffset")) {
                        m.setAccessible(true);
                        offsetMethod = m;
                        break;
                    }
                }
                type = type.getSuperclass();
            }
        }
        if (offsetMethod != null) {
            try {
                Object result = offsetMethod.getParameterCount() == 0
                        ? offsetMethod.invoke(be)
                        : offsetMethod.invoke(be, axis(be));
                if (result instanceof Number number) {
                    return number.floatValue();
                }
            } catch (Throwable ignored) {
                // 取不到就按 0 处理
            }
        }
        return 0F;
    }


    /**
     * 方块朝向在轴上指向正半轴还是负半轴。
     *
     * <p>Create 的弧度是按"轴的正方向"算的；我们的模型不会随朝向翻转，
     * 所以朝向反了的时候要把角度取反，否则和相邻传动杆反着转。</p>
     */
    private static float axisDirection(ElectricEngineBlockEntity be) {
        Direction facing = facing(be);
        return facing.getAxisDirection() == Direction.AxisDirection.POSITIVE ? -1F : 1F;
    }

    private static Direction facing(ElectricEngineBlockEntity be) {
        try {
            return be.getBlockState().getValue(ElectricEngineBlock.FACING);
        } catch (Throwable t) {
            return Direction.NORTH;
        }
    }

    private static Direction.Axis axis(ElectricEngineBlockEntity be) {
        return facing(be).getAxis();
    }

    /** 兜底：原来的本地公式（speed × 0.3°/tick） */
    private static float fallback(ElectricEngineBlockEntity be) {
        float speed = Math.abs(be.getTheoreticalSpeed());
        double ticks = be.getLevel() == null ? 0 : be.getLevel().getGameTime();
        return (float) (speed * 0.3D * ticks);
    }
}
