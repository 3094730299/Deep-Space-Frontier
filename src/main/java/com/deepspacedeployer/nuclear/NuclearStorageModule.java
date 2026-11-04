package com.deepspacedeployer.nuclear;

import com.mojang.serialization.Codec;
import com.deepspacedeployer.nuclear.block.FuelRodStorageBlock;
import com.deepspacedeployer.nuclear.block.FuelRodStorageBlockEntity;
import com.deepspacedeployer.nuclear.compat.MekHeatBridge;
import com.deepspacedeployer.nuclear.core.GeneratorEngine;
import com.deepspacedeployer.nuclear.item.FuelRodItem;
import com.deepspacedeployer.nuclear.menu.StorageMenu;
import com.simibubi.create.api.stress.BlockStressValues;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class NuclearStorageModule {
    public static final String ID = "deepspacedeployer";
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    public static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ID);
    public static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, ID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Long>> ROD_ENERGY = COMPONENTS.register("rod_energy",
        () -> DataComponentType.<Long>builder().persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG).build());
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> ROD_LIFE = COMPONENTS.register("rod_life",
        () -> DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
    public static final DeferredHolder<Block, FuelRodStorageBlock> STORAGE = BLOCKS.register("fuel_rod_storage",
        () -> new FuelRodStorageBlock(BlockBehaviour.Properties.of().strength(5, 12).requiresCorrectToolForDrops()));
    public static final DeferredHolder<Item, BlockItem> STORAGE_ITEM = ITEMS.register("fuel_rod_storage",
        () -> new BlockItem(STORAGE.get(), new Item.Properties()));
    public static final DeferredHolder<Item, FuelRodItem> FUEL_ROD = ITEMS.register("fuel_rod",
        () -> new FuelRodItem(new Item.Properties().stacksTo(1)
            .component(ROD_ENERGY.get(), GeneratorEngine.ROD_ENERGY).component(ROD_LIFE.get(), GeneratorEngine.ROD_LIFE)));
    public static final DeferredHolder<Item, Item> SHELL = ITEMS.registerSimpleItem("fuel_rod_shell");
    public static final DeferredHolder<Item, Item> FUEL = ITEMS.registerSimpleItem("nuclear_fuel");
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FuelRodStorageBlockEntity>> STORAGE_ENTITY = ENTITIES.register("fuel_rod_storage",
        () -> BlockEntityType.Builder.of(FuelRodStorageBlockEntity::new, STORAGE.get()).build(null));
    public static final DeferredHolder<MenuType<?>, MenuType<StorageMenu>> STORAGE_MENU = MENUS.register("fuel_rod_storage",
        () -> IMenuTypeExtension.create(StorageMenu::new));
    static {
        TABS.register("nuclear", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.nuclearstorage"))
            .icon(() -> new ItemStack(STORAGE_ITEM.get())).displayItems((params, out) -> {
                out.accept(STORAGE_ITEM.get()); out.accept(FUEL_ROD.get()); out.accept(SHELL.get()); out.accept(FUEL.get());
            }).build());
    }
    private static final ModConfigSpec CONFIG;
    public static final ModConfigSpec.DoubleValue HEAT_TEMPERATURE;
    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        HEAT_TEMPERATURE = builder.comment("Active heat source temperature in kelvin. 1000 K is a provisional lava-like value; calibrate in your pack.")
            .defineInRange("heatTemperatureKelvin", 1000.0, 300.0, 10000.0);
        CONFIG = builder.build();
    }
    private NuclearStorageModule() {
    }

    public static void init(IEventBus bus, ModContainer container) {
        COMPONENTS.register(bus); BLOCKS.register(bus); ITEMS.register(bus); ENTITIES.register(bus); MENUS.register(bus); TABS.register(bus);
        container.registerConfig(ModConfig.Type.SERVER, CONFIG);
        bus.addListener(NuclearStorageModule::capabilities);
        bus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent event) -> event.enqueueWork(() ->
            BlockStressValues.CAPACITIES.register(STORAGE.get(), () -> GeneratorEngine.STRESS_PER_RPM)));
    }
    private static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, STORAGE_ENTITY.get(),
            (be, side) -> side != null && side != be.getBlockState().getValue(FuelRodStorageBlock.FACING) ? be.energyView : null);
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, STORAGE_ENTITY.get(), (be, side) -> be.inventory);
        if (ModList.get().isLoaded("mekanism")) MekHeatBridge.register(event);
    }
}
