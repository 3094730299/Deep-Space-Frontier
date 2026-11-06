package com.deepspacedeployer.client;

import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.Direction;

import java.lang.reflect.Method;

/**
 * 「这块动能方块现在转到哪个角度」—— 借 Create 自己的算法，和任意传动杆<b>严格同相位</b>。
 *
 * <p>各算各的（{@code speed × 3°/tick × gameTime}）会慢慢和旁边的传动杆漂开，
 * 所以这里直接调 {@code KineticBlockEntityRenderer.getAngleForBe(be, pos, axis)}。
 * 用反射是因为 Create 各版本的签名不完全一样，编译期不绑定；取不到就退回本地公式。</p>
 */
public final class KineticAngle {

    private static Method angleForBe;
    private static boolean lookupDone;

    private KineticAngle() {
    }

    /** 这块方块当前应该转到多少弧度（绕它的传动轴）。 */
    public static float radians(KineticBlockEntity be) {
        if (be.getLevel() == null) {
            return 0F;                       // 物品栏里的假方块实体：不转
        }
        Direction.Axis axis = rotationAxis(be);
        if (axis != null && lookup()) {
            try {
                Object result = angleForBe.invoke(null, be, be.getBlockPos(), axis);
                if (result instanceof Number number) {
                    return number.floatValue();
                }
            } catch (Throwable ignored) {
                // 反射失败就用本地公式
            }
        }
        return fallback(be);
    }

    private static Direction.Axis rotationAxis(KineticBlockEntity be) {
        try {
            if (be.getBlockState().getBlock() instanceof IRotate rotate) {
                return rotate.getRotationAxis(be.getBlockState());
            }
        } catch (Throwable ignored) {
            // 拿不到就当没有轴
        }
        return null;
    }

    private static boolean lookup() {
        if (!lookupDone) {
            lookupDone = true;
            try {
                Class<?> renderer = Class.forName(
                        "com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer");
                for (Method method : renderer.getDeclaredMethods()) {
                    if (method.getName().equals("getAngleForBe") && method.getParameterCount() == 3) {
                        method.setAccessible(true);
                        angleForBe = method;
                        break;
                    }
                }
            } catch (Throwable ignored) {
                angleForBe = null;
            }
        }
        return angleForBe != null;
    }

    /** 兜底：按 转速（deg/tick）× 游戏时间 算，相位可能和传动杆差一点，但不至于不动。 */
    private static float fallback(KineticBlockEntity be) {
        if (be.getLevel() == null) {
            return 0F;
        }
        double degrees = KineticBlockEntity.convertToAngular(be.getTheoreticalSpeed())
                * be.getLevel().getGameTime();
        return (float) Math.toRadians(degrees);
    }
}
