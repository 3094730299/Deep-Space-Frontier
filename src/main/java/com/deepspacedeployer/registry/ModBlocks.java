package com.deepspacedeployer.registry;

import com.deepspacedeployer.DeepSpaceDeployer;
import com.deepspacedeployer.block.MachineBlock;
import com.deepspacedeployer.block.UniversalTerminalBlock;
import com.deepspacedeployer.blockentity.MachineKind;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** 方块注册表 */
public final class ModBlocks {

    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(Registries.BLOCK, DeepSpaceDeployer.MOD_ID);

    public static final DeferredHolder<Block, MachineBlock> FACTORY_TERMINAL = register(MachineKind.TERMINAL);
    public static final DeferredHolder<Block, MachineBlock> FACTORY_CORE = register(MachineKind.CORE);
    public static final DeferredHolder<Block, MachineBlock> MODULE_PRINTER = register(MachineKind.MODULE_PRINTER);
    public static final DeferredHolder<Block, MachineBlock> BUYER = register(MachineKind.BUYER);
    public static final DeferredHolder<Block, MachineBlock> MARKET = register(MachineKind.MARKET);

    /**
     * 「载具打印机」多方块结构的部件格。
     *
     * <p>载具打印机占 3×2×2 = 12 格，只有 1 格是控制器（{@code FACTORY_CORE}），
     * 其余 11 格都是这个方块。它**没有方块实体**（状态里记了列/层/朝向就够）。</p>
     */
    public static final DeferredHolder<Block, com.deepspacedeployer.block.PrinterPartBlock> PRINTER_PART =
            BLOCKS.register("printer_part", () -> new com.deepspacedeployer.block.PrinterPartBlock(
                    Block.Properties.of()
                            .mapColor(net.minecraft.world.level.material.MapColor.METAL)
                            .strength(3.5F, 8.0F)
                            .sound(net.minecraft.world.level.block.SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()));

    /** 通用终端：纯装饰方块（原版方块模型，157 个 element，无 GeckoLib 依赖） */
    public static final DeferredHolder<Block, UniversalTerminalBlock> UNIVERSAL_TERMINAL =
            BLOCKS.register("universal_terminal", () -> new UniversalTerminalBlock(Block.Properties.of()
                    .strength(3.0F)
                    .sound(SoundType.METAL)
                    .noOcclusion()
                    .lightLevel(state -> 7)));

    /**
     * 精构仪 —— <b>1×1×5 装饰性多方块的主体</b>
     * （老板 2026-10-19 的新建模：164 个方块 / 7 段骨骼 / 一条 5 秒制作动画）。
     *
     * <p>整个模型由 GeckoLib 画（{@code PrecisionFabricatorRenderer}），
     * 所以主体方块是隐形的；没装 GeckoLib 时会显示成普通方块。
     * 主体左右各 2 格是 {@link #PRECISION_FABRICATOR_PART}（见 {@code PrecisionFabricatorStructure}）。</p>
     *
     * <p><b>贴图</b>：老板已在 .bbmodel 里画好成品贴图（512×512），
     * 从 bbmodel 的内嵌贴图导出到 {@code textures/block/precision_fabricator.png}；
     * geo 声明 256、PNG 取 2 倍。源模型与贴图同步在 {@code art/建模计划/}。</p>
     */
    public static final DeferredHolder<Block, com.deepspacedeployer.block.PrecisionFabricatorBlock>
            PRECISION_FABRICATOR = BLOCKS.register("precision_fabricator",
                    () -> new com.deepspacedeployer.block.PrecisionFabricatorBlock(Block.Properties.of()
                            .strength(3.0F)
                            .sound(SoundType.METAL)
                            .noOcclusion()
                            .lightLevel(state -> 5)));

    /**
     * 精构仪多方块结构的部件格（主体左右各 2 格，共 4 格）。
     *
     * <p>和载具打印机的 {@code printer_part} 一样：<b>没有方块实体</b>
     * （状态里记了 {@code slot} + {@code facing} 就够），不画自己，
     * 但碰撞占满本格。破坏任一个部件格都会由 {@code PrecisionFabricatorPartBlock}
     * 连主体一起拆掉。</p>
     *
     * <p>⚠️ 部件格<b>不发光的</b>：主体那格的 {@code lightLevel(5)} 只加一份光，
     * 别再给 4 个部件格各加一份。</p>
     */
    public static final DeferredHolder<Block, com.deepspacedeployer.block.PrecisionFabricatorPartBlock>
            PRECISION_FABRICATOR_PART = BLOCKS.register("precision_fabricator_part",
                    () -> new com.deepspacedeployer.block.PrecisionFabricatorPartBlock(Block.Properties.of()
                            .mapColor(net.minecraft.world.level.material.MapColor.METAL)
                            .strength(3.0F)
                            .sound(SoundType.METAL)
                            .noOcclusion()));

    /**
     * 深空货币银行：全局方块，不绑公司、无等级。
     *
     * <p>没有方块实体：手持银行卡右键，卡留在手里，服务端按手找到卡再操作。</p>
     */
    public static final DeferredHolder<Block, com.deepspacedeployer.block.CurrencyBankBlock>
            CURRENCY_BANK = BLOCKS.register("currency_bank",
                    () -> new com.deepspacedeployer.block.CurrencyBankBlock(Block.Properties.of()
                            .mapColor(net.minecraft.world.level.material.MapColor.METAL)
                            .strength(4.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()));

    /**
     * 高腐蚀溶液（流体方块）。
     *
     * <p>参数照着水的液体方块抄：无碰撞、可被替换、不掉落、不挡光。
     * 真正的危害不在这里，在 {@code corrosion/CorrosiveErosion}：它只溶 Sable 物理结构。</p>
     */
    public static final DeferredHolder<Block, com.deepspacedeployer.block.CorrosiveLiquidBlock>
            CORROSIVE_SOLUTION = BLOCKS.register(com.deepspacedeployer.fluid.ModFluids.NAME,
                    () -> new com.deepspacedeployer.block.CorrosiveLiquidBlock(
                            com.deepspacedeployer.fluid.ModFluids.CORROSIVE_STILL.get(),
                            Block.Properties.of()
                                    .mapColor(net.minecraft.world.level.material.MapColor.COLOR_GREEN)
                                    .replaceable()
                                    .noCollission()
                                    .strength(100.0F)
                                    .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)
                                    .noLootTable()
                                    .liquid()
                                    .sound(SoundType.EMPTY)));

    /**
     * 硫磺水晶（老板 2026-10-24）：贴图直接用桌面那张「硫磺水晶底色.png」。
     *
     * <p>会和酸蚀沉积物外壳一起在腐蚀群系地下生成「硫磺晶洞」（原版紫水晶晶洞的模板）。</p>
     */
    public static final DeferredHolder<Block, Block> SULFUR_CRYSTAL = BLOCKS.register("sulfur_crystal",
            () -> new Block(Block.Properties.of()
                    .mapColor(net.minecraft.world.level.material.MapColor.COLOR_YELLOW)
                    .strength(2.0F)
                    .lightLevel(state -> 8)                     // 会发光的水晶
                    .sound(SoundType.GLASS)
                    .requiresCorrectToolForDrops()));

    /**
     * 酸蚀沉积物（老板 2026-10-24）：绿黑混杂、带绿色光斑。
     *
     * <p>它不是被"腐蚀掉"，而是免疫清单里的方块（矿物除外）泡在溶液里
     * <b>缓慢沉积</b>转变而来的残渣（见 {@code corrosion/WorldCorrosion}）。</p>
     */
    public static final DeferredHolder<Block, Block> ACID_SEDIMENT = BLOCKS.register("acid_sediment",
            () -> new Block(Block.Properties.of()
                    .mapColor(net.minecraft.world.level.material.MapColor.COLOR_GREEN)
                    .strength(1.5F)
                    .lightLevel(state -> 4)                 // 光斑会发光
                    .sound(SoundType.GRAVEL)
                    .requiresCorrectToolForDrops()));

    private static DeferredHolder<Block, MachineBlock> register(MachineKind kind) {
        return BLOCKS.register(kind.id(), () -> new MachineBlock(kind));
    }

    /** 按种类取方块（GUI、掉落物、世界生成都要用） */
    public static MachineBlock get(MachineKind kind) {
        return switch (kind) {
            case TERMINAL -> FACTORY_TERMINAL.get();
            case CORE -> FACTORY_CORE.get();
            case MODULE_PRINTER -> MODULE_PRINTER.get();
            case BUYER -> BUYER.get();
            case MARKET -> MARKET.get();
        };
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
    }

    private ModBlocks() {
    }
    /** 酸蚀采集器：Create 应力驱动，挖坑里的酸蚀沉积物 */
    /** 基础蓄电池（GeckoLib 模型） */
    public static final DeferredHolder<Block, com.deepspacedeployer.power.BasicBatteryBlock> BASIC_BATTERY =
            BLOCKS.register("basic_battery", () -> new com.deepspacedeployer.power.BasicBatteryBlock(
                    Block.Properties.of()
                            .mapColor(net.minecraft.world.level.material.MapColor.METAL)
                            .strength(3.0F)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()));

    /** 核料棒堆（1~20 根，GeckoLib 模型） */
    public static final DeferredHolder<Block, com.deepspacedeployer.nuclear.NuclearRodBlock> NUCLEAR_ROD =
            BLOCKS.register("nuclear_rod", () -> new com.deepspacedeployer.nuclear.NuclearRodBlock(
                    Block.Properties.of()
                            .mapColor(net.minecraft.world.level.material.MapColor.METAL)
                            .strength(1.0F)
                            .noOcclusion()
                            .noCollission()
                            .instabreak()));

    /** 基础发电机（GeckoLib 模型 + 铜线圈装配；动能 → FE） */
    public static final DeferredHolder<Block, com.deepspacedeployer.power.GeneratorBlock> GENERATOR =
            BLOCKS.register("generator", () -> new com.deepspacedeployer.power.GeneratorBlock(
                    Block.Properties.of()
                            .mapColor(net.minecraft.world.level.material.MapColor.METAL)
                            .strength(4.0F)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()));

    /** 电线接点：贴在任意方块六个面上的小接线柱（3 轴都支持） */
    public static final DeferredHolder<Block, com.deepspacedeployer.power.wire.WireConnectorBlock> WIRE_CONNECTOR =
            BLOCKS.register("wire_connector", () -> new com.deepspacedeployer.power.wire.WireConnectorBlock(
                    Block.Properties.of()
                            .mapColor(net.minecraft.world.level.material.MapColor.COLOR_ORANGE)
                            .strength(0.6F)
                            .noOcclusion()
                            .noCollission()));

    /** 铜线圈（方块形态）：发电机的转子零件，也能单独摆在地上 */
    public static final DeferredHolder<Block, com.deepspacedeployer.power.CopperCoilBlock> COPPER_COIL =
            BLOCKS.register("copper_coil", () -> new com.deepspacedeployer.power.CopperCoilBlock(
                    Block.Properties.of()
                            .mapColor(net.minecraft.world.level.material.MapColor.COLOR_ORANGE)
                            .strength(2.0F)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()));

    /** 铀矿（掉落物按原版矿石逻辑：精准采集掉方块，否则掉铀矿石） */
    public static final DeferredHolder<Block, Block> URANIUM_ORE = BLOCKS.register("uranium_ore",
            () -> new Block(Block.Properties.of()
                    .mapColor(net.minecraft.world.level.material.MapColor.STONE)
                    .strength(3.0F, 3.0F)
                    .requiresCorrectToolForDrops()));

    /** 深层铀矿 */
    public static final DeferredHolder<Block, Block> DEEPSLATE_URANIUM_ORE = BLOCKS.register("deepslate_uranium_ore",
            () -> new Block(Block.Properties.of()
                    .mapColor(net.minecraft.world.level.material.MapColor.DEEPSLATE)
                    .strength(4.5F, 3.0F)
                    .requiresCorrectToolForDrops()
                    .sound(net.minecraft.world.level.block.SoundType.DEEPSLATE)));

    /** 基础电力发动机（Create 动能方块 + FE） */
    public static final DeferredHolder<Block, com.deepspacedeployer.power.ElectricEngineBlock> ELECTRIC_ENGINE =
            BLOCKS.register("electric_engine", () -> new com.deepspacedeployer.power.ElectricEngineBlock(
                    Block.Properties.of()
                            .mapColor(net.minecraft.world.level.material.MapColor.METAL)
                            .strength(4.0F)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()));

    public static final DeferredHolder<Block, com.deepspacedeployer.harvester.AcidHarvesterBlock> ACID_HARVESTER =
            BLOCKS.register("acid_harvester", () -> new com.deepspacedeployer.harvester.AcidHarvesterBlock(
                    Block.Properties.of()
                            .mapColor(net.minecraft.world.level.material.MapColor.METAL)
                            .strength(4.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()));

    /** 防腐方块（老板 2026-10-25）：完全不参与腐蚀，也不长沉积物 */
    public static final DeferredHolder<Block, Block> ANTI_CORROSION_BLOCK =
            BLOCKS.register("anti_corrosion_block", () -> new Block(Block.Properties.of()
                    .mapColor(net.minecraft.world.level.material.MapColor.METAL)
                    .strength(5.0F, 1200.0F)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()));

    /** 小型油仓（GeckoLib 模型） */
    public static final DeferredHolder<Block, com.deepspacedeployer.block.OilTankBlock> OIL_TANK =
            BLOCKS.register("oil_tank", () -> new com.deepspacedeployer.block.OilTankBlock(
                    Block.Properties.of()
                            .mapColor(net.minecraft.world.level.material.MapColor.METAL)
                            .strength(3.0F)
                            .sound(SoundType.METAL)
                            .noOcclusion()));

}
