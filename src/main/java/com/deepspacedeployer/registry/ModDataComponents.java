package com.deepspacedeployer.registry;

import com.deepspacedeployer.DeepSpaceDeployer;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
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

    public static void register(IEventBus bus) {
        TYPES.register(bus);
    }

    private ModDataComponents() {
    }
}
