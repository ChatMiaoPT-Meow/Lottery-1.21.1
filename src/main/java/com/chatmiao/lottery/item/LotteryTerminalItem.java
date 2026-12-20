package com.chatmiao.lottery.item;

import com.chatmiao.lottery.LotteryConfig;
import com.chatmiao.lottery.logic.TerminalService;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

/** OP-only hand-held tool: configure lottery types and print tickets. */
public class LotteryTerminalItem extends Item {
    public LotteryTerminalItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer sp) {
            if (!LotteryConfig.hasOpPermission(sp)) {
                sp.sendOverlayMessage(Component.translatable("message.lottery.no_permission").withStyle(ChatFormatting.RED));
                return InteractionResult.FAIL;
            }
            TerminalService.openMenu(sp);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("tooltip.lottery.terminal").withStyle(ChatFormatting.GRAY));
    }
}
