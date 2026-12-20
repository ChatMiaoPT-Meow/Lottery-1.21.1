package com.chatmiao.lottery.block;

import com.chatmiao.lottery.ModRegistry;
import com.chatmiao.lottery.item.ScratchTicketItem;
import com.chatmiao.lottery.logic.ScratchRound;
import com.chatmiao.lottery.logic.ScratchService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.Containers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.UUID;

/**
 * State of one scratch table: who is using it, which ticket type, how many unscratched tickets are
 * loaded ({@link #stock}) and the ticket currently being scratched ({@link #round}, result already locked).
 */
public class ScratchTableBlockEntity extends BlockEntity {
    public UUID owner;
    public String ownerName = "";
    public int typeId;
    public int stock;
    public ScratchRound round;
    public int nextRoundId = 1;

    public ScratchTableBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.SCRATCH_TABLE_BE.get(), pos, state);
    }

    public boolean isEmpty() {
        return stock <= 0 && round == null;
    }

    /** Clears ownership when nothing is left, syncs the top texture and marks dirty. */
    public void changed() {
        if (isEmpty()) {
            owner = null;
            ownerName = "";
            typeId = 0;
            stock = 0;
        }
        setChanged();
        if (level != null && !level.isClientSide()) {
            BlockState state = getBlockState();
            boolean has = !isEmpty();
            if (state.hasProperty(ScratchTableBlock.HAS_TICKET) && state.getValue(ScratchTableBlock.HAS_TICKET) != has) {
                level.setBlock(worldPosition, state.setValue(ScratchTableBlock.HAS_TICKET, has), 3);
            }
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level != null) {
            dropContents(level, pos);
        }
        super.preRemoveSideEffects(pos, state);
    }

    /** Called when the block is broken: unscratched tickets drop, a locked winning ticket drops as won. */
    public void dropContents(Level level, BlockPos pos) {
        if (level.isClientSide()) return;
        int left = stock;
        while (left > 0 && typeId > 0) {
            int n = Math.min(left, 64);
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, ScratchTicketItem.create(typeId, n));
            left -= n;
        }
        if (round != null && round.won()) {
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5,
                    ScratchService.winningTicket(round, ownerName));
        }
        stock = 0;
        round = null;
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (owner != null) out.store("owner", UUIDUtil.CODEC, owner);
        out.putString("ownerName", ownerName);
        out.putInt("typeId", typeId);
        out.putInt("stock", stock);
        out.putInt("nextRoundId", nextRoundId);
        if (round != null) out.store("round", ScratchRound.CODEC, round);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        owner = in.read("owner", UUIDUtil.CODEC).orElse(null);
        ownerName = in.getStringOr("ownerName", "");
        typeId = in.getIntOr("typeId", 0);
        stock = in.getIntOr("stock", 0);
        nextRoundId = Math.max(1, in.getIntOr("nextRoundId", 1));
        round = in.read("round", ScratchRound.CODEC).orElse(null);
    }
}
