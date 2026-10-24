package com.deepspacedeployer.corrosion;

import com.deepspacedeployer.DeepSpaceDeployer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.reflect.Method;

/**
 * Sable 的<b>单方块质量</b>接口（反射）。
 *
 * <p>签名按 {@code sable-neoforge-2.0.6.jar} 校对：</p>
 * <pre>
 * dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper
 *   public static double getMass(BlockGetter, BlockPos, BlockState)
 * </pre>
 *
 * <p>实现是：方块算实心（{@code VoxelNeighborhoodState.isSolid}）就取它自己的
 * {@code sable:mass} 属性，否则 0。Sable 自带的默认值（数据包
 * {@code data/sable/physics_block_properties/}）：</p>
 * <ul>
 *   <li>{@code #sable:normal} → 1.0（双台阶 2.0）</li>
 *   <li>{@code #sable:light} → 0.5（双台阶 1.0）</li>
 *   <li>{@code #sable:heavy} → 2.0（双台阶 4.0）</li>
 *   <li>床岩 1000、飞轮 4.0 …</li>
 * </ul>
 * <p>所以实际可用区间大致 0.5 ~ 4.0。</p>
 */
public final class SableBlockMass {

    private static final String HELPER = "dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper";

    private static boolean probed;
    private static boolean ok;
    private static Method getMass;

    private static synchronized void probe() {
        if (probed) {
            return;
        }
        probed = true;
        try {
            Class<?> helper = Class.forName(HELPER);
            getMass = helper.getMethod("getMass", BlockGetter.class, BlockPos.class, BlockState.class);
            ok = true;
            DeepSpaceDeployer.LOGGER.info("[深空铸造体][腐蚀] 已接上 Sable 单方块质量接口（2~8 秒按质量排序）");
        } catch (Throwable t) {
            ok = false;
            DeepSpaceDeployer.LOGGER.info("[深空铸造体][腐蚀] 没有 Sable 单方块质量接口，世界方块腐蚀用固定秒数：{}",
                    t.toString());
        }
    }

    public static boolean available() {
        probe();
        return ok;
    }

    /** 单方块质量；拿不到返回 -1 */
    public static double mass(BlockGetter level, BlockPos pos, BlockState state) {
        if (!available()) {
            return -1.0D;
        }
        try {
            Object value = getMass.invoke(null, level, pos, state);
            return value instanceof Double d ? d : -1.0D;
        } catch (Throwable t) {
            return -1.0D;
        }
    }

    private SableBlockMass() {
    }
}
