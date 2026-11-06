package com.deepspacedeployer.registry;

import com.deepspacedeployer.DeepSpaceDeployer;
import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 数据组件：让「油仓物品」能携带流体。
 *
 * <p>满网拆仓时掉落的油仓物品带这个组件，重新放下时流体灌回仓里。</p>
 */
public final class ModDataComponents {

    public static final DeferredRegister<DataComponentType<?>> TYPES =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, DeepSpaceDeployer.MOD_ID);

    /** 油仓里存的流体 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<FluidStack>> TANK_FLUID =
            TYPES.register("tank_fluid", () -> DataComponentType.<FluidStack>builder()
                    .persistent(FluidStack.CODEC)
                    .networkSynchronized(FluidStack.STREAM_CODEC)
                    .build());

    /** 蓄电池里存了多少 FE（拆下来带走，重新放下灌回去） */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> BATTERY_ENERGY =
            TYPES.register("battery_energy", () -> DataComponentType.<Integer>builder()
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build());

    /** 发电机：物品上记着"装着铜线圈"（整台拆下来再放回去，线圈不用重新装） */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> GENERATOR_COIL =
            TYPES.register("generator_coil", () -> DataComponentType.<Boolean>builder()
                    .persistent(Codec.BOOL)
                    .networkSynchronized(ByteBufCodecs.BOOL)
                    .build());

    /** 发电机：内部缓冲还剩多少 FE（拆下来带走，重新放下灌回去） */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> GENERATOR_ENERGY =
            TYPES.register("generator_energy", () -> DataComponentType.<Integer>builder()
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build());

    public static void register(IEventBus bus) {
        TYPES.register(bus);
    }

    private ModDataComponents() {
    }
}
