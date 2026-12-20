package com.chatmiao.lottery;

import com.chatmiao.lottery.block.RedeemStationBlock;
import com.chatmiao.lottery.block.ScratchTableBlock;
import com.chatmiao.lottery.block.ScratchTableBlockEntity;
import com.chatmiao.lottery.item.LotteryTerminalItem;
import com.chatmiao.lottery.item.OpBlockItem;
import com.chatmiao.lottery.item.ScratchTicketItem;
import com.chatmiao.lottery.item.WinTicketData;
import com.chatmiao.lottery.item.WinningTicketItem;
import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModRegistry {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(LotteryMod.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(LotteryMod.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, LotteryMod.MODID);
    public static final DeferredRegister<DataComponentType<?>> COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, LotteryMod.MODID);
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, LotteryMod.MODID);

    // ---- data components ----
    /** Lottery type number on an unscratched ticket. Same number => identical stacks => stackable. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> TICKET_TYPE =
            COMPONENTS.register("ticket_type", () -> DataComponentType.<Integer>builder()
                    .persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
    /** Voucher type on a gacha voucher. Same type => identical stacks => stackable. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> VOUCHER_TYPE =
            COMPONENTS.register("voucher_type", () -> DataComponentType.<Integer>builder()
                    .persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
    /** Data on a winning ticket: its unique win id plus display info. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<WinTicketData>> WIN_TICKET =
            COMPONENTS.register("win_ticket", () -> DataComponentType.<WinTicketData>builder()
                    .persistent(WinTicketData.CODEC).networkSynchronized(WinTicketData.STREAM_CODEC).build());

    // ---- blocks ----
    private static BlockBehaviour.Properties stationProps(BlockBehaviour.Properties base, MapColor color) {
        // Effectively indestructible for non-OPs (see CommonEvents), immune to explosions and pistons.
        return base.mapColor(color).strength(2.5F, 3600000.0F)
                .sound(SoundType.WOOD).pushReaction(PushReaction.IMMOVEABLE);
    }

    public static final DeferredBlock<ScratchTableBlock> SCRATCH_TABLE =
            BLOCKS.registerBlock("scratch_table", ScratchTableBlock::new,
                    props -> stationProps(props, MapColor.COLOR_GREEN).noOcclusion());
    public static final DeferredBlock<RedeemStationBlock> REDEEM_STATION =
            BLOCKS.registerBlock("redeem_station", RedeemStationBlock::new,
                    props -> stationProps(props, MapColor.COLOR_RED).noOcclusion()
                            .lightLevel(s -> s.getValue(RedeemStationBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER ? 7 : 0));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ScratchTableBlockEntity>> SCRATCH_TABLE_BE =
            BLOCK_ENTITIES.register("scratch_table", () ->
                    new BlockEntityType<>(ScratchTableBlockEntity::new, SCRATCH_TABLE.get()));

    // ---- items ----
    public static final DeferredItem<LotteryTerminalItem> LOTTERY_TERMINAL = ITEMS.registerItem("lottery_terminal",
            LotteryTerminalItem::new, props -> props.stacksTo(1).rarity(Rarity.EPIC));
    public static final DeferredItem<ScratchTicketItem> SCRATCH_TICKET = ITEMS.registerItem("scratch_ticket",
            ScratchTicketItem::new, props -> props.stacksTo(64));
    public static final DeferredItem<WinningTicketItem> WINNING_TICKET = ITEMS.registerItem("winning_ticket",
            WinningTicketItem::new, props -> props.stacksTo(1).rarity(Rarity.RARE));
    public static final DeferredItem<com.chatmiao.lottery.item.VoucherItem> VOUCHER = ITEMS.registerItem("voucher",
            com.chatmiao.lottery.item.VoucherItem::new, props -> props.stacksTo(64).rarity(Rarity.UNCOMMON));
    public static final DeferredItem<OpBlockItem> SCRATCH_TABLE_ITEM = ITEMS.registerItem("scratch_table",
            props -> new OpBlockItem(SCRATCH_TABLE.get(), props.useBlockDescriptionPrefix()));
    public static final DeferredItem<OpBlockItem> REDEEM_STATION_ITEM = ITEMS.registerItem("redeem_station",
            props -> new OpBlockItem(REDEEM_STATION.get(), props.useBlockDescriptionPrefix().stacksTo(16)));

    // ---- creative tab ----
    // Always listed (no "operator items" option needed): the items guard themselves on the server — the terminal
    // refuses non-operators and the station blocks can only be placed by operators.
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("main", () ->
            CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.lottery"))
                    .icon(() -> new ItemStack(SCRATCH_TICKET.get()))
                    .displayItems((params, out) -> {
                        out.accept(LOTTERY_TERMINAL.get());
                        out.accept(SCRATCH_TABLE_ITEM.get());
                        out.accept(REDEEM_STATION_ITEM.get());
                    })
                    .build());

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        COMPONENTS.register(bus);
        TABS.register(bus);
    }

    private ModRegistry() {}
}
