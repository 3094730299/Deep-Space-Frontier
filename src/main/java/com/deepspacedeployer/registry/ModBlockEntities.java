package com.deepspacedeployer.registry;

import com.deepspacedeployer.DeepSpaceDeployer;
import com.deepspacedeployer.blockentity.MachineBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, DeepSpaceDeployer.MOD_ID);

    /**
     * 四个功能方块共用同一个方块实体类型。
     *
     * <p>⚠️ <b>每加一个 MachineKind，这里的方块清单也一定要加上</b> ——
     * 漏了的后果是：放置那个方块时原版 {@code BlockEntity.validateBlockState} 发现
     * "这个方块不在本类型的合法方块里"，直接抛
     * {@code Invalid block entity ... got Block{deepspacedeployer:market}} → 客户端崩。
     * （寄售市场就漏过一次，见 docs/设计决策.md §2.38/§2.39。）</p>
     */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MachineBlockEntity>> MACHINE =
            BLOCK_ENTITIES.register("machine", () -> BlockEntityType.Builder.of(
                    MachineBlockEntity::new,
                    ModBlocks.FACTORY_TERMINAL.get(),
                    ModBlocks.FACTORY_CORE.get(),
                    ModBlocks.MODULE_PRINTER.get(),
                    ModBlocks.BUYER.get(),
                    ModBlocks.MARKET.get()
            ).build(null));

    /** 通用终端的方块实体（只为动画渲染服务，不存数据） */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.deepspacedeployer.blockentity.UniversalTerminalBlockEntity>>
            UNIVERSAL_TERMINAL = BLOCK_ENTITIES.register("universal_terminal", () -> BlockEntityType.Builder.of(
                    com.deepspacedeployer.blockentity.UniversalTerminalBlockEntity::new,
                    ModBlocks.UNIVERSAL_TERMINAL.get()).build(null));

    /** 精构仪（装饰方块）的方块实体 —— 只为了让 GeckoLib 有东西可画 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.deepspacedeployer.blockentity.PrecisionFabricatorBlockEntity>>
            PRECISION_FABRICATOR = BLOCK_ENTITIES.register("precision_fabricator", () -> BlockEntityType.Builder.of(
                    com.deepspacedeployer.blockentity.PrecisionFabricatorBlockEntity::new,
                    ModBlocks.PRECISION_FABRICATOR.get()).build(null));

    /** 深空货币银行：两个共享卡槽。 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.deepspacedeployer.blockentity.CurrencyBankBlockEntity>>
            CURRENCY_BANK = BLOCK_ENTITIES.register("currency_bank", () -> BlockEntityType.Builder.of(
                    com.deepspacedeployer.blockentity.CurrencyBankBlockEntity::new,
                    ModBlocks.CURRENCY_BANK.get()).build(null));

    public static void register(IEventBus modEventBus) {
        BLOCK_ENTITIES.register(modEventBus);
    }

    private ModBlockEntities() {
    }



    /** 酸蚀采集器 */
    /** 基础蓄电池 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.deepspacedeployer.power.BasicBatteryBlockEntity>>
            BASIC_BATTERY = BLOCK_ENTITIES.register("basic_battery", () -> BlockEntityType.Builder.of(
                    com.deepspacedeployer.power.BasicBatteryBlockEntity::new,
                    ModBlocks.BASIC_BATTERY.get()).build(null));

    /** 核料棒堆 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.deepspacedeployer.nuclear.NuclearRodBlockEntity>>
            NUCLEAR_ROD = BLOCK_ENTITIES.register("nuclear_rod", () -> BlockEntityType.Builder.of(
                    com.deepspacedeployer.nuclear.NuclearRodBlockEntity::new,
                    ModBlocks.NUCLEAR_ROD.get()).build(null));

    /** 基础电力发动机 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.deepspacedeployer.power.ElectricEngineBlockEntity>>
            ELECTRIC_ENGINE = BLOCK_ENTITIES.register("electric_engine", () -> BlockEntityType.Builder.of(
                    com.deepspacedeployer.power.ElectricEngineBlockEntity::new,
                    ModBlocks.ELECTRIC_ENGINE.get()).build(null));

    /** 基础发电机（动能 → FE，吃应力的从动件） */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.deepspacedeployer.power.GeneratorBlockEntity>>
            GENERATOR = BLOCK_ENTITIES.register("generator", () -> BlockEntityType.Builder.of(
                    com.deepspacedeployer.power.GeneratorBlockEntity::new,
                    ModBlocks.GENERATOR.get()).build(null));

    /** 电线接点（存连线 + 搬电） */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.deepspacedeployer.power.wire.WireConnectorBlockEntity>>
            WIRE_CONNECTOR = BLOCK_ENTITIES.register("wire_connector", () -> BlockEntityType.Builder.of(
                    com.deepspacedeployer.power.wire.WireConnectorBlockEntity::new,
                    ModBlocks.WIRE_CONNECTOR.get()).build(null));

    /** 铜线圈（方块形态，只为 GeckoLib 渲染） */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.deepspacedeployer.power.CopperCoilBlockEntity>>
            COPPER_COIL = BLOCK_ENTITIES.register("copper_coil", () -> BlockEntityType.Builder.of(
                    com.deepspacedeployer.power.CopperCoilBlockEntity::new,
                    ModBlocks.COPPER_COIL.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.deepspacedeployer.harvester.AcidHarvesterBlockEntity>>
            ACID_HARVESTER = BLOCK_ENTITIES.register("acid_harvester", () -> BlockEntityType.Builder.of(
                    com.deepspacedeployer.harvester.AcidHarvesterBlockEntity::new,
                    ModBlocks.ACID_HARVESTER.get()).build(null));

    /** 小型油仓 */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.deepspacedeployer.blockentity.OilTankBlockEntity>>
            OIL_TANK = BLOCK_ENTITIES.register("oil_tank", () -> BlockEntityType.Builder.of(
                    com.deepspacedeployer.blockentity.OilTankBlockEntity::new,
                    ModBlocks.OIL_TANK.get()).build(null));

}
