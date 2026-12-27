package com.chatmiao.lottery.item;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/**
 * Stored on a winning ticket. Only {@link #winId} matters to the server; everything else is a copy
 * for the tooltip. The real prize is always read from the server ledger at redemption.
 */
public record WinTicketData(String winId, int typeId, String typeName, String winner, Component prize) {

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        tag.putString("win_id", winId == null ? "" : winId);
        tag.putInt("type_id", typeId);
        tag.putString("type_name", typeName == null ? "" : typeName);
        tag.putString("winner", winner == null ? "" : winner);
        tag.putString("prize", Component.Serializer.toJson(prize == null ? Component.empty() : prize));
        return tag;
    }

    public static WinTicketData fromTag(CompoundTag tag) {
        if (tag == null || !tag.contains("win_id")) return null;
        String winId = tag.getString("win_id");
        if (winId.isEmpty()) return null;
        int typeId = tag.getInt("type_id");
        String typeName = tag.getString("type_name");
        String winner = tag.getString("winner");
        Component prize = Component.empty();
        String prizeJson = tag.getString("prize");
        if (!prizeJson.isEmpty()) {
            try {
                Component parsed = Component.Serializer.fromJson(prizeJson);
                if (parsed != null) prize = parsed;
            } catch (Exception ignored) {
                prize = Component.literal(prizeJson);
            }
        }
        return new WinTicketData(winId, typeId, typeName, winner, prize);
    }
}
