package com.chatmiao.lottery.client;

import com.chatmiao.lottery.network.Payloads;
import net.minecraft.core.BlockPos;

/**
 * Common face of the ticket-round screens (刮刮卡 / 翻牌 / 转轮): what {@link ClientBridge} needs to route server
 * state packets to an already-open screen instead of opening a new one. Implemented by {@link PlayScreen} and by
 * {@code ScratchScreen}. {@code onClose()} is inherited from {@link net.minecraft.client.gui.screens.Screen}.
 */
public interface RoundScreen {
    /** Block position of the ticket machine; {@link BlockPos#ZERO} for hub rounds. */
    BlockPos pos();

    /** True when this round was started from the gacha hub (not from a ticket block). */
    boolean isHub();

    /** True when {@code state} is a follow-up of this block round (same pos, same round style, round != null). */
    boolean accepts(Payloads.ScratchState state);

    /** True when {@code state} is a follow-up of this hub round (hub screen with the same round style). */
    boolean accepts(Payloads.HubState state);

    /** Apply a fresh server state to the open screen (re-roll / "再来一次" / reopened round). */
    void setState(Payloads.ScratchState state);

    void setState(Payloads.HubState state);

    /** Close the screen (Screen#onClose). */
    void onClose();
}
