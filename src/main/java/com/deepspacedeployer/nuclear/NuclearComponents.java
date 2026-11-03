package com.deepspacedeployer.nuclear;

import com.deepspacedeployer.DeepSpaceDeployer;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 核燃料棒的两个进度条（1.21 没有物品 NBT，必须用 DataComponents）。
 *
 * <ul>
 *   <li>{@link #FUEL_TOTAL}：剩余总发电量（FE），发电时下降</li>
 *   <li>{@link #FUEL_LIFE}：剩余寿命（tick），停止发电时下降</li>
 * </ul>
 */
public final class NuclearComponents {

    public static final DeferredRegister<DataComponentType<?>> COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, DeepSpaceDeployer.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Long>> FUEL_TOTAL =
            COMPONENTS.register("fuel_total", () -> DataComponentType.<Long>builder()
                    .persistent(com.mojang.serialization.Codec.LONG)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_LONG)
                    .build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> FUEL_LIFE =
            COMPONENTS.register("fuel_life", () -> DataComponentType.<Integer>builder()
                    .persistent(com.mojang.serialization.Codec.INT)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT)
                    .build());

    private NuclearComponents() {
    }

    public static void register(IEventBus bus) {
        COMPONENTS.register(bus);
    }
}
