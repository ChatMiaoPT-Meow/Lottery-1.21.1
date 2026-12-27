package com.chatmiao.lottery.client;

import com.chatmiao.lottery.client.shop.ShopClientCompat;
import com.chatmiao.lottery.data.PlayStyle;
import com.chatmiao.lottery.data.TicketNames;
import com.chatmiao.lottery.data.VoucherNames;
import com.chatmiao.lottery.data.WishAnimStyle;
import com.chatmiao.lottery.network.Payloads;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Entry points for client-bound packets. Only ever invoked on the physical client. */
public final class ClientBridge {

    public static void syncNames(Payloads.SyncNames p) {
        TicketNames.replaceAll(p.names());
    }

    public static void openTerminal(Payloads.OpenTerminal p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TerminalScreen screen) {
            screen.update(p);
        } else {
            mc.setScreen(new TerminalScreen(p));
        }
    }

    public static void openMichiConfig(Payloads.OpenMichiConfig p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof RewardConfiguratorScreen screen) {
            screen.update(p);
        } else {
            mc.setScreen(new RewardConfiguratorScreen(p));
        }
    }

    public static void openMenu(Payloads.OpenMenu p) {
        Minecraft.getInstance().setScreen(new TerminalMenuScreen(p));
    }

    public static void openPrizePools(Payloads.OpenPrizePools p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof PrizePoolScreen screen) {
            screen.update(p);
        } else {
            mc.setScreen(new PrizePoolScreen(p));
        }
    }

    public static void scratchState(Payloads.ScratchState p) {
        Minecraft mc = Minecraft.getInstance();
        if (p.round() == null) {
            if (mc.screen instanceof RoundScreen screen && screen.pos().equals(p.pos())) screen.onClose();
            return;
        }
        if (mc.screen instanceof RoundScreen screen && screen.accepts(p)) {
            screen.setState(p);
        } else {
            mc.setScreen(PlayScreen.create(p));
        }
    }

    public static void syncVouchers(Payloads.SyncVouchers p) {
        VoucherNames.replaceAll(p.info());
    }

    public static void openVouchers(Payloads.OpenVouchers p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof VoucherScreen screen) {
            screen.update(p);
        } else {
            mc.setScreen(new VoucherScreen(p));
        }
    }

    public static void openHub(Payloads.OpenHub p) {
        GachaClientState.updateHub(p);
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof GachaScreen screen) {
            screen.update(p);
        } else if (ShopClientCompat.isShopHostScreen(mc.screen)) {
            // Stay inside Module-Shop's ShopScreen: GachaAddonPage reads live GachaClientState in place!
        } else {
            mc.setScreen(new GachaScreen(p));
        }
    }

    public static void hubState(Payloads.HubState p) {
        Minecraft mc = Minecraft.getInstance();
        if (p.round().revealedMask == 0) {
            WishAnimStyle anim = WishAnimStyle.byId(p.round().wishAnim);
            if (p.round().playStyle() == PlayStyle.MATCH) {
                mc.setScreen(PlayScreen.create(p));
            } else if (anim == WishAnimStyle.RUNE_SEAL) {
                mc.setScreen(new SummonScreen(p));
            } else {
                // CARD_DEAL -> CardScreen (deck dealing + charge pillars + MythicScreen cutaway)
                // VAULT_REEL -> CaseScreen (shaking chest + 10 reels + rare crawl + MythicScreen cutaway)
                mc.setScreen(PlayScreen.create(p));
            }
        } else if (mc.screen instanceof RoundScreen screen && screen.accepts(p)) {
            screen.setState(p);
        } else {
            mc.setScreen(PlayScreen.create(p));
        }
    }

    public static void hubHistory(Payloads.HubHistory p) {
        GachaClientState.updateHistory(p.records());
        if (Minecraft.getInstance().screen instanceof GachaScreen screen) {
            screen.setHistory(p.records());
        }
    }

    public static void openRedeem(Payloads.OpenRedeem p) {
        Minecraft.getInstance().setScreen(new RedeemScreen(p));
    }

    public static void redeemResult(Payloads.RedeemResult p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof RedeemScreen screen) {
            screen.onResult(p);
        } else if (mc.player != null) {
            for (Component c : p.errors()) mc.player.displayClientMessage(c, false);
        }
    }

    private ClientBridge() {}
}
