package com.chatmiao.lottery.item;

import com.chatmiao.lottery.LotteryConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;

/** Block item that only operators may place. */
public class OpBlockItem extends BlockItem {
    public OpBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        Player player = context.getPlayer();
        if (player != null && !LotteryConfig.hasOpPermission(player)) {
            if (!context.getLevel().isClientSide()) {
                player.sendOverlayMessage(Component.translatable("message.lottery.no_permission").withStyle(ChatFormatting.RED));
            }
            return InteractionResult.FAIL;
        }
        return super.place(context);
    }
}
