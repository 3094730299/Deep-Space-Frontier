package com.deepspacedeployer.impact;

import com.simibubi.create.api.behaviour.movement.MovementBehaviour;
import com.simibubi.create.api.stress.BlockStressValues;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

import java.util.List;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ImpactDrillRegistry {

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ImpactDrillModule.MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ImpactDrillModule.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ImpactDrillModule.MOD_ID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ImpactDrillModule.MOD_ID);
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, ImpactDrillModule.MOD_ID);

    public static final DeferredRegister<DataComponentType<?>> DATA_COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, ImpactDrillModule.MOD_ID);

    /** The connector a cable was first clicked on, while the player is picking the far end. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlockPos>> CABLE_LINK_START =
            DATA_COMPONENTS.register("cable_link_start", () -> DataComponentType.<BlockPos>builder()
                    .persistent(BlockPos.CODEC)
                    .networkSynchronized(BlockPos.STREAM_CODEC)
                    .build());

    /** The end a neutrino connector was first pointed at, while it waits for the other one. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlockPos>> NEUTRINO_LINK_START =
            DATA_COMPONENTS.register("neutrino_link_start", () -> DataComponentType.<BlockPos>builder()
                    .persistent(BlockPos.CODEC)
                    .networkSynchronized(BlockPos.STREAM_CODEC)
                    .build());

    /**
     * A loot box's 27 slots, kept on the item itself the way a shulker box keeps its contents, so
     * every box carries its own haul and two of them never share one. Most of those slots are
     * empty, so both codecs have to be the OPTIONAL ones: the plain variants reject an empty stack
     * and the connection dies with "Empty ItemStack not allowed" the moment the box is synced.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<List<ItemStack>>> LOOT_BOX_CONTENTS =
            DATA_COMPONENTS.register("loot_box_contents", () -> DataComponentType.<List<ItemStack>>builder()
                    .persistent(ItemStack.OPTIONAL_CODEC.listOf())
                    .networkSynchronized(ItemStack.OPTIONAL_STREAM_CODEC.apply(net.minecraft.network.codec.ByteBufCodecs.list()))
                    .build());

    // ---------------------------------------------------------------- motors

    public static final DeferredBlock<ImpactMotorBlock> ANDESITE_IMPACT_MOTOR = BLOCKS.register(
            "andesite_impact_motor", () -> new ImpactMotorBlock(motorProperties(), MotorTier.ANDESITE));
    public static final DeferredBlock<ImpactMotorBlock> BRASS_IMPACT_MOTOR = BLOCKS.register(
            "brass_impact_motor", () -> new ImpactMotorBlock(motorProperties(), MotorTier.BRASS));
    public static final DeferredBlock<ImpactMotorBlock> INDUSTRIAL_IMPACT_MOTOR = BLOCKS.register(
            "industrial_impact_motor", () -> new ImpactMotorBlock(motorProperties(), MotorTier.INDUSTRIAL));

    public static final DeferredItem<BlockItem> ANDESITE_IMPACT_MOTOR_ITEM =
            ITEMS.registerSimpleBlockItem("andesite_impact_motor", ANDESITE_IMPACT_MOTOR);
    public static final DeferredItem<BlockItem> BRASS_IMPACT_MOTOR_ITEM =
            ITEMS.registerSimpleBlockItem("brass_impact_motor", BRASS_IMPACT_MOTOR);
    public static final DeferredItem<BlockItem> INDUSTRIAL_IMPACT_MOTOR_ITEM =
            ITEMS.registerSimpleBlockItem("industrial_impact_motor", INDUSTRIAL_IMPACT_MOTOR);

    // ---------------------------------------------------------------- drill bits
    // A bit is both a part you mount on a motor (like a tyre on an offroad wheel mount) and
    // a block, so the same item can also be loaded into a Create Big Cannons barrel.

    public static final DeferredBlock<DrillBitBlock> SHORT_DRILL_BIT = BLOCKS.register(
            "short_drill_bit", () -> new DrillBitBlock(bitProperties(), 1));
    public static final DeferredBlock<DrillBitBlock> MEDIUM_DRILL_BIT = BLOCKS.register(
            "medium_drill_bit", () -> new DrillBitBlock(bitProperties(), 2));
    public static final DeferredBlock<DrillBitBlock> LONG_DRILL_BIT = BLOCKS.register(
            "long_drill_bit", () -> new DrillBitBlock(bitProperties(), 3));

    public static final DeferredItem<DrillBitBlockItem> SHORT_DRILL_BIT_ITEM = ITEMS.register(
            "short_drill_bit", () -> new DrillBitBlockItem(SHORT_DRILL_BIT.get(), new Item.Properties(), 1));
    public static final DeferredItem<DrillBitBlockItem> MEDIUM_DRILL_BIT_ITEM = ITEMS.register(
            "medium_drill_bit", () -> new DrillBitBlockItem(MEDIUM_DRILL_BIT.get(), new Item.Properties(), 2));
    public static final DeferredItem<DrillBitBlockItem> LONG_DRILL_BIT_ITEM = ITEMS.register(
            "long_drill_bit", () -> new DrillBitBlockItem(LONG_DRILL_BIT.get(), new Item.Properties(), 3));

    /** Intermediate the sequenced assembly passes through while a bit is being made. */
    public static final DeferredItem<Item> DRILL_BIT_BLANK = ITEMS.register(
            "drill_bit_blank", () -> new Item(new Item.Properties()));

    // ---------------------------------------------------------------- sawmill

    public static final DeferredBlock<SawmillEngineBlock> SAWMILL_ENGINE_SMALL = BLOCKS.register(
            "sawmill_engine_small", () -> new SawmillEngineBlock(motorProperties(), MotorTier.ANDESITE, 1));
    public static final DeferredBlock<SawmillEngineBlock> SAWMILL_ENGINE_MEDIUM = BLOCKS.register(
            "sawmill_engine_medium", () -> new SawmillEngineBlock(motorProperties(), MotorTier.BRASS, 2));
    public static final DeferredBlock<SawmillEngineBlock> SAWMILL_ENGINE_HEAVY = BLOCKS.register(
            "sawmill_engine_heavy", () -> new SawmillEngineBlock(motorProperties(), MotorTier.INDUSTRIAL, 3));

    public static final DeferredItem<BlockItem> SAWMILL_ENGINE_SMALL_ITEM =
            ITEMS.registerSimpleBlockItem("sawmill_engine_small", SAWMILL_ENGINE_SMALL);
    public static final DeferredItem<BlockItem> SAWMILL_ENGINE_MEDIUM_ITEM =
            ITEMS.registerSimpleBlockItem("sawmill_engine_medium", SAWMILL_ENGINE_MEDIUM);
    public static final DeferredItem<BlockItem> SAWMILL_ENGINE_HEAVY_ITEM =
            ITEMS.registerSimpleBlockItem("sawmill_engine_heavy", SAWMILL_ENGINE_HEAVY);

    public static final DeferredItem<SawBladeItem> SAW_BLADE_SMALL = ITEMS.register(
            "saw_blade_small", () -> new SawBladeItem(new Item.Properties(), 1));
    public static final DeferredItem<SawBladeItem> SAW_BLADE_MEDIUM = ITEMS.register(
            "saw_blade_medium", () -> new SawBladeItem(new Item.Properties(), 2));
    public static final DeferredItem<SawBladeItem> SAW_BLADE_HEAVY = ITEMS.register(
            "saw_blade_heavy", () -> new SawBladeItem(new Item.Properties(), 3));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SawmillEngineBlockEntity>> SAWMILL_BE =
            BLOCK_ENTITY_TYPES.register("sawmill_engine", () -> BlockEntityType.Builder
                    .of((pos, state) -> new SawmillEngineBlockEntity(sawmillEntityType(), pos, state),
                            SAWMILL_ENGINE_SMALL.get(), SAWMILL_ENGINE_MEDIUM.get(), SAWMILL_ENGINE_HEAVY.get())
                    .build(null));

    // ---------------------------------------------------------------- chainsaw bar
    // A bar is a block rather than a part in a slot: it has to turn about the axis across its own
    // length for the chain drive, and a block entity parked inside the engine could not do that.

    public static final DeferredBlock<ChainBarBlock> CHAIN_BAR = BLOCKS.register(
            "chain_bar", () -> new ChainBarBlock(bitProperties()));

    public static final DeferredItem<ChainBarItem> CHAIN_BAR_ITEM = ITEMS.register(
            "chain_bar", () -> new ChainBarItem(CHAIN_BAR.get(), new Item.Properties()));

    public static final DeferredItem<ChainItem> SAW_CHAIN = ITEMS.register(
            "saw_chain", () -> new ChainItem(new Item.Properties()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ChainBarBlockEntity>> CHAIN_BAR_BE =
            BLOCK_ENTITY_TYPES.register("chain_bar", () -> BlockEntityType.Builder
                    .of((pos, state) -> new ChainBarBlockEntity(chainBarEntityType(), pos, state), CHAIN_BAR.get())
                    .build(null));

    // ---------------------------------------------------------------- power cable
    // Two connectors and a cable between them: a Forge Energy link that works across physics
    // structures, which is the one thing no other block in the pack can do.

    public static final DeferredBlock<CableConnectorBlock> CABLE_CONNECTOR = BLOCKS.register(
            "cable_connector", () -> new CableConnectorBlock(bitProperties()));

    public static final DeferredItem<BlockItem> CABLE_CONNECTOR_ITEM =
            ITEMS.registerSimpleBlockItem("cable_connector", CABLE_CONNECTOR);

    public static final DeferredItem<CableItem> CABLE = ITEMS.register(
            "cable", () -> new CableItem(new Item.Properties()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CableConnectorBlockEntity>> CABLE_CONNECTOR_BE =
            BLOCK_ENTITY_TYPES.register("cable_connector", () -> BlockEntityType.Builder
                    .of(CableConnectorBlockEntity::new, CABLE_CONNECTOR.get())
                    .build(null));

    // ---------------------------------------------------------------- radio
    // A set, the mast it wires to, and the wire between them. Two sets hear each other when the
    // frequency, the key and the range all line up.

    public static final DeferredBlock<RadioBlock> RADIO = BLOCKS.register(
            "radio", () -> new RadioBlock(bitProperties()));

    public static final DeferredItem<BlockItem> RADIO_ITEM =
            ITEMS.registerSimpleBlockItem("radio", RADIO);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RadioBlockEntity>> RADIO_BE =
            BLOCK_ENTITY_TYPES.register("radio", () -> BlockEntityType.Builder
                    .of(RadioBlockEntity::new, RADIO.get())
                    .build(null));

    public static final DeferredBlock<AntennaBlock> RADIO_ANTENNA = BLOCKS.register(
            "radio_antenna", () -> new AntennaBlock(bitProperties()));

    public static final DeferredItem<BlockItem> RADIO_ANTENNA_ITEM =
            ITEMS.registerSimpleBlockItem("radio_antenna", RADIO_ANTENNA);

    public static final DeferredItem<RadioWireItem> RADIO_WIRE = ITEMS.register(
            "radio_wire", () -> new RadioWireItem(new Item.Properties()));

    // ---------------------------------------------------------------- block entity

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ImpactMotorBlockEntity>> IMPACT_MOTOR_BE =
            BLOCK_ENTITY_TYPES.register("impact_motor", () -> BlockEntityType.Builder
                    .of((pos, state) -> new ImpactMotorBlockEntity(motorEntityType(), pos, state),
                            ANDESITE_IMPACT_MOTOR.get(), BRASS_IMPACT_MOTOR.get(), INDUSTRIAL_IMPACT_MOTOR.get())
                    .build(null));

    /**
     * Bits get their own type even though they extend CBC's projectile block entity: CBC's
     * type does not list them as valid blocks, and placing a block whose type does not know
     * it throws on construction.
     */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DrillBitBlockEntity>> DRILL_BIT_BE =
            BLOCK_ENTITY_TYPES.register("drill_bit", () -> BlockEntityType.Builder
                    .of((pos, state) -> new DrillBitBlockEntity(bitEntityType(), pos, state),
                            SHORT_DRILL_BIT.get(), MEDIUM_DRILL_BIT.get(), LONG_DRILL_BIT.get())
                    .build(null));

    // ---------------------------------------------------------------- flight control
    // A thruster, the console that flies it, and the link between them. None of this means anything
    // without Sable's physics structures underneath, so on a pack without Aeronautics the three are
    // simply not registered rather than registered and then crashing when something touches them.

    /** Whether there is a physics engine here to fly a hull with. */
    private static final boolean FLIGHT = SableCompat.isAvailable();

    /** Non-null only when {@link #FLIGHT}: the code that puts these in the tab has to check. */
    public static final DeferredBlock<SmallThrusterBlock> SMALL_THRUSTER = FLIGHT
            ? BLOCKS.register("small_thruster", () -> new SmallThrusterBlock(bitProperties())) : null;

    public static final DeferredItem<BlockItem> SMALL_THRUSTER_ITEM = FLIGHT
            ? ITEMS.register("small_thruster", () -> new HintBlockItem(SMALL_THRUSTER.get(),
            new Item.Properties(),
            "impact_drill.hint.thruster_push", "impact_drill.hint.thruster_control")) : null;

    public static final DeferredBlock<HullCoreBlock> HULL_CORE = FLIGHT
            ? BLOCKS.register("hull_core", () -> new HullCoreBlock(motorProperties())) : null;

    /** The pilot's chair: where a pilot sits and takes the controls. */
    public static final DeferredBlock<ControlSeatBlock> CONTROL_SEAT = FLIGHT
            ? BLOCKS.register("control_seat", () -> new ControlSeatBlock(motorProperties())) : null;

    public static final DeferredItem<BlockItem> CONTROL_SEAT_ITEM = FLIGHT
            ? ITEMS.register("control_seat", () -> new HintBlockItem(CONTROL_SEAT.get(),
            new Item.Properties(), "impact_drill.hint.control_seat")) : null;

    /** The chair's seat itself, which is an entity because a passenger has to be one. */
    public static final DeferredHolder<EntityType<?>, EntityType<ControlSeatEntity>> CONTROL_SEAT_ENTITY =
            ENTITY_TYPES.register("control_seat", () -> EntityType.Builder
                    .<ControlSeatEntity>of(ControlSeatEntity::new, MobCategory.MISC)
                    .sized(0.6f, 0.6f).noSummon().build("control_seat"));

    public static final DeferredItem<BlockItem> HULL_CORE_ITEM = FLIGHT
            ? ITEMS.register("hull_core", () -> new HintBlockItem(HULL_CORE.get(),
            new Item.Properties(), "impact_drill.hint.hull_core_use")) : null;

    public static final DeferredItem<NeutrinoConnectorItem> NEUTRINO_CONNECTOR = FLIGHT
            ? ITEMS.register("neutrino_connector",
            () -> new NeutrinoConnectorItem(new Item.Properties().stacksTo(1))) : null;

    /** The tool a captain tunes a hull core with: sneak and right-click a core with it. */
    public static final DeferredItem<MultiToolItem> MULTI_TOOL = FLIGHT
            ? ITEMS.register("multi_tool", () -> new MultiToolItem(new Item.Properties().stacksTo(1))) : null;

    /**
     * The connector's mode. A plain number rather than an enum so the component needs no codec of
     * its own, and small enough that it is the same whether it came off the wire or off the disk.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> NEUTRINO_MODE =
            DATA_COMPONENTS.register("neutrino_mode", () -> DataComponentType.<Integer>builder()
                    .persistent(com.mojang.serialization.Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build());

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SmallThrusterBlockEntity>>
            SMALL_THRUSTER_BE = FLIGHT
            ? BLOCK_ENTITY_TYPES.register("small_thruster", () -> BlockEntityType.Builder
            .of(SmallThrusterBlockEntity::new, SMALL_THRUSTER.get())
            .build(null)) : null;

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ControlSeatBlockEntity>> CONTROL_SEAT_BE =
            FLIGHT ? BLOCK_ENTITY_TYPES.register("control_seat", () -> BlockEntityType.Builder
                    .of(ControlSeatBlockEntity::new, CONTROL_SEAT.get())
                    .build(null)) : null;

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<HullCoreBlockEntity>> HULL_CORE_BE =
            FLIGHT
            ? BLOCK_ENTITY_TYPES.register("hull_core", () -> BlockEntityType.Builder
            .of(HullCoreBlockEntity::new, HULL_CORE.get())
            .build(null)) : null;

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN_TAB = CREATIVE_MODE_TABS.register(
            "impact",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.impact_drill"))
                    .icon(() -> new ItemStack(INDUSTRIAL_IMPACT_MOTOR.get()))
                    .displayItems((parameters, output) -> {
                        output.accept(ANDESITE_IMPACT_MOTOR.get());
                        output.accept(BRASS_IMPACT_MOTOR.get());
                        output.accept(INDUSTRIAL_IMPACT_MOTOR.get());
                        output.accept(SHORT_DRILL_BIT.get());
                        output.accept(MEDIUM_DRILL_BIT.get());
                        output.accept(LONG_DRILL_BIT.get());
                        output.accept(SAWMILL_ENGINE_SMALL.get());
                        output.accept(SAWMILL_ENGINE_MEDIUM.get());
                        output.accept(SAWMILL_ENGINE_HEAVY.get());
                        output.accept(SAW_BLADE_SMALL.get());
                        output.accept(SAW_BLADE_MEDIUM.get());
                        output.accept(SAW_BLADE_HEAVY.get());
                        output.accept(CHAIN_BAR_ITEM.get());
                        output.accept(SAW_CHAIN.get());
                        output.accept(CABLE_CONNECTOR_ITEM.get());
                        output.accept(CABLE.get());
                        output.accept(RADIO_ITEM.get());
                        output.accept(RADIO_ANTENNA_ITEM.get());
                        output.accept(RADIO_WIRE.get());
                        if (FLIGHT) {
                            output.accept(HULL_CORE_ITEM.get());
        output.accept(CONTROL_SEAT_ITEM.get());
                            output.accept(SMALL_THRUSTER_ITEM.get());
                            output.accept(NEUTRINO_CONNECTOR.get());
                            output.accept(MULTI_TOOL.get());
                        }
                    })
                    .build());

    private ImpactDrillRegistry() {
    }

    private static BlockEntityType<?> motorEntityType() {
        return IMPACT_MOTOR_BE.get();
    }

    private static BlockEntityType<?> sawmillEntityType() {
        return SAWMILL_BE.get();
    }

    private static BlockEntityType<?> chainBarEntityType() {
        return CHAIN_BAR_BE.get();
    }

    private static BlockEntityType<?> bitEntityType() {
        return DRILL_BIT_BE.get();
    }

    private static BlockBehaviour.Properties motorProperties() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL)
                .strength(2.0f, 40.0f)
                .sound(SoundType.METAL)
                .noOcclusion()
                .requiresCorrectToolForDrops();
    }

    private static BlockBehaviour.Properties bitProperties() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL)
                .strength(3.0f, 8.0f)
                .sound(SoundType.METAL)
                .noOcclusion();
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITY_TYPES.register(modEventBus);
        ENTITY_TYPES.register(modEventBus);
        CREATIVE_MODE_TABS.register(modEventBus);
        DATA_COMPONENTS.register(modEventBus);
        modEventBus.addListener(ImpactDrillRegistry::registerCapabilities);
        modEventBus.addListener(ImpactDrillRegistry::onCommonSetup);
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, IMPACT_MOTOR_BE.get(),
                (be, side) -> be.getFluidHandler(side));
        // a cable end is a plain Forge Energy storage to every other mod's machines
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, CABLE_CONNECTOR_BE.get(),
                (be, side) -> be.getEnergy());
    }

    private static void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            // Create scales impact by network speed, so each tier draws impact x rated speed:
            // 512 / 1536 / 4096 SU.
            registerStress(ANDESITE_IMPACT_MOTOR.get(), MotorTier.ANDESITE);
            registerStress(BRASS_IMPACT_MOTOR.get(), MotorTier.BRASS);
            registerStress(INDUSTRIAL_IMPACT_MOTOR.get(), MotorTier.INDUSTRIAL);
            registerStress(SAWMILL_ENGINE_SMALL.get(), MotorTier.ANDESITE);
            registerStress(SAWMILL_ENGINE_MEDIUM.get(), MotorTier.BRASS);
            registerStress(SAWMILL_ENGINE_HEAVY.get(), MotorTier.INDUSTRIAL);
            // the bar is driven through its own side shaft, so it is billed for its own power
            BlockStressValues.IMPACTS.register(CHAIN_BAR.get(), () -> 8.0f);
            // Lets the motor mine while it is carried by a Create contraption.
            MovementBehaviour.REGISTRY.register(ANDESITE_IMPACT_MOTOR.get(), new ImpactDrillMovementBehaviour());
            MovementBehaviour.REGISTRY.register(BRASS_IMPACT_MOTOR.get(), new ImpactDrillMovementBehaviour());
            MovementBehaviour.REGISTRY.register(INDUSTRIAL_IMPACT_MOTOR.get(), new ImpactDrillMovementBehaviour());
        });
    }

    private static void registerStress(Block block, MotorTier tier) {
        BlockStressValues.IMPACTS.register(block, tier::stressImpactPerRpm);
    }
}
