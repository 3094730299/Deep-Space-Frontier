package com.deepspacedeployer.item;

import com.deepspacedeployer.power.BasicBatteryBlockEntity;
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
 * 基础蓄电池的方块物品：物品栏/手上/掉落物都用 3D 模型渲染（和发动机同一套逻辑）。
 *
 * <p>物品模型写 {@code builtin/entity}，由
 * {@link com.deepspacedeployer.client.BasicBatteryItemRenderer} 用 GeckoLib 画，
 * 和放下的方块是同一个模型，不再用 2D 贴图。</p>
 *
 * <p>拆下来时电量存在数据组件 {@link ModDataComponents#BATTERY_ENERGY} 里，
 * 重新放下会灌回方块实体（和油仓带流体同一个套路）。</p>
 */
public class BasicBatteryItem extends BlockItem {

    public BasicBatteryItem(Block block, Properties properties) {
        super(block, properties);
    }

    /** 造一个"带着电量"的蓄电池物品（0 就不挂组件，保持干净）。 */
    public static ItemStack withEnergy(ItemStack stack, int energy) {
        int clamped = Math.max(0, Math.min(BasicBatteryBlockEntity.ENERGY_CAPACITY, energy));
        if (clamped > 0) {
            stack.set(ModDataComponents.BATTERY_ENERGY.get(), clamped);
        }
        return stack;
    }

    /** 读物品里的电量（没有组件就是 0）。 */
    public static int energyOf(ItemStack stack) {
        Integer stored = stack.get(ModDataComponents.BATTERY_ENERGY.get());
        return stored == null ? 0 : Math.max(0, Math.min(BasicBatteryBlockEntity.ENERGY_CAPACITY, stored));
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        // 先读组件：放完最后一块后手上这摞会变空，空的 ItemStack 就取不到组件了
        int stored = energyOf(context.getItemInHand());
        InteractionResult result = super.place(context);
        if (!context.getLevel().isClientSide
                && context.getLevel().getBlockState(context.getClickedPos()).is(this.getBlock())) {
            if (stored > 0
                    && context.getLevel().getBlockEntity(context.getClickedPos())
                    instanceof BasicBatteryBlockEntity battery) {
                battery.setEnergyDirect(stored);
            }
        }
        return result;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context,
                                List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable("deepspacedeployer.goggles.battery_store",
                        String.format(Locale.ROOT, "%,d", energyOf(stack)),
                        String.format(Locale.ROOT, "%,d", BasicBatteryBlockEntity.ENERGY_CAPACITY))
                .withStyle(ChatFormatting.GOLD));
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            @Override
            public net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return com.deepspacedeployer.client.BasicBatteryItemRenderer.get();
            }
        });
    }
}
