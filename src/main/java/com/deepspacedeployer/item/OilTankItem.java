package com.deepspacedeployer.item;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

import com.deepspacedeployer.blockentity.OilTankBlockEntity;
import com.deepspacedeployer.registry.ModDataComponents;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.function.Consumer;

/**
 * 小型油仓的方块物品：<b>物品栏/手上/掉落物都用 3D 模型渲染</b>。
 *
 * <p>做法：物品模型写 {@code builtin/entity}，由 {@link com.deepspacedeployer.client.OilTankItemRenderer}
 * 这个 BEWLR 用 GeckoLib 的模型画出来（和放下的方块同一个模型）。</p>
 */
public class OilTankItem extends BlockItem {

    public OilTankItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            @Override
            public net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return com.deepspacedeployer.client.OilTankItemRenderer.get();
            }
        });
    }

    @Override
    public net.minecraft.world.InteractionResult place(BlockPlaceContext context) {
        // 先读组件：放完最后一个后手上这摞会变空，空的 ItemStack 就取不到组件了
        FluidStack stored = context.getItemInHand().get(ModDataComponents.TANK_FLUID.get());
        net.minecraft.world.InteractionResult result = super.place(context);
        if (!context.getLevel().isClientSide
                && context.getLevel().getBlockState(context.getClickedPos()).is(this.getBlock())) {
            if (stored != null && !stored.isEmpty()) {
                if (context.getLevel().getBlockEntity(context.getClickedPos()) instanceof OilTankBlockEntity tank) {
                    tank.getTank().setFluid(stored.copy());
                    tank.setChanged();
                }
            }
        }
        return result;
    }


    /** 米黄色（奶油色） */
    private static final int CREAM = 0xF5DEB3;

    @Override
    public void appendHoverText(net.minecraft.world.item.ItemStack stack,
                                net.minecraft.world.item.Item.TooltipContext context,
                                java.util.List<net.minecraft.network.chat.Component> tooltip,
                                net.minecraft.world.item.TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        FluidStack stored = stack.get(ModDataComponents.TANK_FLUID.get());
        String name = (stored == null || stored.isEmpty())
                ? "空"
                : stored.getHoverName().getString();
        int amount = (stored == null || stored.isEmpty()) ? 0 : stored.getAmount();
        String line = name + " " + amount + "mb/" + OilTankBlockEntity.CAPACITY + "mb";
        tooltip.add(net.minecraft.network.chat.Component.literal(line)
                .withStyle(style -> style.withColor(CREAM)));
    }

}
