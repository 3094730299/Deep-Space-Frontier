package com.deepspacedeployer.registry;

import com.deepspacedeployer.Company;
import com.deepspacedeployer.DeepSpaceDeployer;
import com.deepspacedeployer.Tier;
import com.deepspacedeployer.blockentity.MachineKind;
import com.deepspacedeployer.economy.CurrencyDenomination;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {

    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, DeepSpaceDeployer.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup." + DeepSpaceDeployer.MOD_ID + ".main"))
                    .icon(() -> new ItemStack(ModItems.CURRENCY_BANK.get()))
                    .displayItems((parameters, output) -> {
                        // 卡：主卡 / 副卡（老板说"卡保留"）
                        // 卡：唯一一种（旧副卡只保留注册 id 做存档迁移，不在创造栏发放）
                        // 高腐蚀溶液桶 + 酸蚀沉积物（2026-10-24 新内容）
                        output.accept(ModItems.CORROSIVE_BUCKET.get());
                        output.accept(ModItems.ACID_SEDIMENT.get());
                        output.accept(ModItems.SULFUR_CRYSTAL.get());
                        output.accept(ModItems.ACID_HARVESTER.get());
                        output.accept(ModItems.ANTI_CORROSION_BLOCK.get());
                        output.accept(ModItems.OIL_TANK.get());
                        output.accept(ModItems.ACID_SEDIMENT_DUST.get());

                        output.accept(ModItems.BLUEPRINT_VOUCHER.get());
                        output.accept(ModItems.TIER_UPGRADE_KIT.get());
                        // 2026-11-02 老板定：只保留实验集团，其他公司暂时不做 ——
                        // 创造栏只显示 DEFAULT 这一套（其余公司的注册还留着，防老存档/战利品表报错）
                        Company active = Company.DEFAULT;
                        output.accept(ModItems.licenseItem(active));
                        // 实体货币：只摆 DEFAULT 那 6 种面额
                        for (CurrencyDenomination denomination : CurrencyDenomination.VALUES) {
                            output.accept(ModItems.currencyItem(active, denomination));
                        }
                        // 通用终端：纯装饰方块
                        output.accept(ModItems.UNIVERSAL_TERMINAL.get());
                        // 精构仪：装饰方块（老板 2026-10-19 新建模，暂时只当摆设）
                        output.accept(ModItems.PRECISION_FABRICATOR.get());
                        output.accept(ModItems.NUCLEAR_ROD.get());
                        // 铀矿（2026-11-04）
                        output.accept(ModItems.URANIUM_ORE.get());
                        output.accept(ModItems.DEEPSLATE_URANIUM_ORE.get());
                        output.accept(ModItems.RAW_URANIUM.get());
                        // 合并进来的模块：冲击钻 / 核燃料棒存储仓（2026-11-04 归并进主栏）
                        com.deepspacedeployer.impact.ImpactDrillRegistry.addToTab(output);
                        com.deepspacedeployer.nuclear.NuclearStorageModule.addToTab(output);
                        output.accept(ModItems.BASIC_BATTERY.get());
                        // 基础电力发动机（2026-11-03）
                        output.accept(ModItems.ELECTRIC_ENGINE.get());
                        // 基础发电机 + 它的装配部件：铜线圈（2026-11-06）
                        output.accept(ModItems.GENERATOR.get());
                        output.accept(ModItems.COPPER_COIL.get());
                        // 电线：接点 + 细/粗两档（2026-11-07）
                        output.accept(ModItems.WIRE_CONNECTOR.get());
                        output.accept(ModItems.THIN_WIRE.get());
                        output.accept(ModItems.THICK_WIRE.get());
                        // 深空货币银行：全局功能方块（无公司、无等级）
                        output.accept(ModItems.CURRENCY_BANK.get());
                        // 功能方块：有归属的机器只摆 DEFAULT 一套；收购机 3 个等级；
                        // 无归属的（寄售市场）就一件。
                        for (MachineKind kind : MachineKind.values()) {
                            if (kind == MachineKind.BUYER) {
                                for (Tier tier : Tier.VALUES) {
                                    output.accept(ModItems.machineStack(kind, tier));
                                }
                            } else if (kind.isCompanyBound()) {
                                ItemStack stack = ModItems.machineStack(kind, Company.DEFAULT);
                                if (!stack.isEmpty()) {
                                    output.accept(stack);
                                }
                            } else {
                                ItemStack stack = ModItems.machineStack(kind, Company.DEFAULT);
                                if (!stack.isEmpty()) {
                                    output.accept(stack);
                                }
                            }
                        }
                    })
                    .build());

    public static void register(IEventBus modEventBus) {
        TABS.register(modEventBus);
    }

    private ModCreativeTabs() {
    }
}
