package com.deepspacedeployer.block;

import com.deepspacedeployer.blockentity.CurrencyBankBlockEntity;
import com.deepspacedeployer.menu.CurrencyBankMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 深空货币银行（全局方块，不绑公司、无等级）。
 *
 * <p>P2 账户制：<b>右键直接开界面</b>，没有插卡/取卡、没有共享库存——
 * 界面里操作的是<b>打开界面那个玩家</b>自己的账户，现金槽也只是他这份菜单的临时缓冲。
 * 所以方块被拆、被炸都不会掉出钱。</p>
 */
public class CurrencyBankBlock extends Block implements EntityBlock {

    public CurrencyBankBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CurrencyBankBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof CurrencyBankBlockEntity bank)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            openBank(serverPlayer, bank);
        }
        return InteractionResult.SUCCESS;
    }

    private static void openBank(ServerPlayer player, CurrencyBankBlockEntity bank) {
        player.openMenu(new SimpleMenuProvider(
                (windowId, inventory, p) -> new CurrencyBankMenu(windowId, inventory, bank),
                Component.translatable("gui.deepspacedeployer.bank_title")));
        bank.sendTo(player);
    }
}
