package com.deepspacedeployer.item;

import com.deepspacedeployer.power.GeneratorBlockEntity;
import com.deepspacedeployer.registry.ModDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * 基础发电机的方块物品：物品栏 / 手上 / 掉落物都用 3D 模型渲染（和发动机、蓄电池同一套）。
 *
 * <p>物品模型写 {@code builtin/entity}，由
 * {@link com.deepspacedeployer.client.GeneratorItemRenderer} 用 GeckoLib 画 ——
 * 同一个模型，<b>读 NBT 决定显不显示铜线圈骨骼</b>（老板 2026-11-06 定的方案）。</p>
 *
 * <p>整台拆下来时线圈状态（{@link ModDataComponents#GENERATOR_COIL}）和电量
 * （{@link ModDataComponents#GENERATOR_ENERGY}）跟着物品走，重新放下会灌回方块实体。</p>
 */
public class GeneratorItem extends BlockItem {

    public GeneratorItem(Block block, Properties properties) {
        super(block, properties);
    }

    /** 造一个"带着线圈状态 + 电量"的发电机物品（默认值就不挂组件，保持干净）。 */
    public static ItemStack withState(ItemStack stack, boolean coil, int energy) {
        if (coil) {
            stack.set(ModDataComponents.GENERATOR_COIL.get(), true);
        }
        int clamped = Math.max(0, Math.min(GeneratorBlockEntity.ENERGY_CAPACITY, energy));
        if (clamped > 0) {
            stack.set(ModDataComponents.GENERATOR_ENERGY.get(), clamped);
        }
        return stack;
    }

    /** 这个物品上记的线圈状态（没组件 = 没装线圈）。 */
    public static boolean hasCoil(ItemStack stack) {
        return Boolean.TRUE.equals(stack.get(ModDataComponents.GENERATOR_COIL.get()));
    }

    /** 这个物品上记的电量（没组件 = 0）。 */
    public static int energyOf(ItemStack stack) {
        Integer stored = stack.get(ModDataComponents.GENERATOR_ENERGY.get());
        return stored == null ? 0
                : Math.max(0, Math.min(GeneratorBlockEntity.ENERGY_CAPACITY, stored));
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        // 先读组件：放完最后一块后手上这摞会变空，空的 ItemStack 就取不到组件了
        boolean coil = hasCoil(context.getItemInHand());
        int energy = energyOf(context.getItemInHand());
        InteractionResult result = super.place(context);
        if (!context.getLevel().isClientSide
                && context.getLevel().getBlockState(context.getClickedPos()).is(this.getBlock())
                && context.getLevel().getBlockEntity(context.getClickedPos())
                instanceof GeneratorBlockEntity generator) {
            generator.setCoilInstalled(coil);
            generator.setEnergyDirect(energy);
        }
        return result;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context,
                                List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable(hasCoil(stack)
                        ? "deepspacedeployer.goggles.generator_coil_on"
                        : "deepspacedeployer.goggles.generator_coil_off")
                .withStyle(hasCoil(stack) ? ChatFormatting.GOLD : ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("deepspacedeployer.goggles.generator_buffer",
                        String.format(Locale.ROOT, "%,d", energyOf(stack)),
                        String.format(Locale.ROOT, "%,d", GeneratorBlockEntity.ENERGY_CAPACITY))
                .withStyle(ChatFormatting.YELLOW));
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            @Override
            public net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return com.deepspacedeployer.client.GeneratorItemRenderer.get();
            }
        });
    }
}
