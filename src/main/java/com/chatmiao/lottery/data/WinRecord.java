package com.chatmiao.lottery.data;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Server ledger entry for one winning ticket. A multi-draw ticket holds all of its prizes in one record. */
public final class WinRecord {
    public String winId;
    public int typeId;
    public String typeName;
    public List<Prize> prizes = new ArrayList<>();
    public UUID winnerId;
    public String winnerName;
    public long rolledAt;
    public boolean redeemed;
    public long redeemedAt;
    public UUID redeemerId;
    public String redeemerName = "";

    public CompoundTag save(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        tag.putString("winId", winId);
        tag.putInt("typeId", typeId);
        tag.putString("typeName", typeName);
        ListTag list = new ListTag();
        for (Prize p : prizes) list.add(p.save(provider));
        tag.put("prizes", list);
        // the first prize is also kept under the old key so older versions of the mod can still read the record
        if (!prizes.isEmpty()) tag.put("prize", prizes.get(0).save(provider));
        LotteryNbt.putUuid(tag, "winner", winnerId);
        tag.putString("winnerName", winnerName);
        tag.putLong("rolledAt", rolledAt);
        tag.putBoolean("redeemed", redeemed);
        if (redeemed) {
            tag.putLong("redeemedAt", redeemedAt);
            LotteryNbt.putUuid(tag, "redeemer", redeemerId);
            tag.putString("redeemerName", redeemerName);
        }
        return tag;
    }

    public static WinRecord load(CompoundTag tag, HolderLookup.Provider provider) {
        WinRecord r = new WinRecord();
        r.winId = tag.getStringOr("winId", "");
        r.typeId = tag.getIntOr("typeId", 0);
        r.typeName = tag.getStringOr("typeName", "");
        if (tag.contains("prizes")) {
            for (CompoundTag t : LotteryNbt.compoundList(tag, "prizes")) r.prizes.add(Prize.load(t, provider));
        } else if (tag.contains("prize")) {
            r.prizes.add(Prize.load(tag.getCompoundOrEmpty("prize"), provider));
        }
        r.prizes.removeIf(p -> p.item().isEmpty() || p.count() <= 0);
        r.winnerId = LotteryNbt.getUuid(tag, "winner");
        r.winnerName = tag.getStringOr("winnerName", "");
        r.rolledAt = tag.getLongOr("rolledAt", 0L);
        r.redeemed = tag.getBooleanOr("redeemed", false);
        if (r.redeemed) {
            r.redeemedAt = tag.getLongOr("redeemedAt", 0L);
            r.redeemerId = LotteryNbt.getUuid(tag, "redeemer");
            r.redeemerName = tag.getStringOr("redeemerName", "");
        }
        return r;
    }
}
