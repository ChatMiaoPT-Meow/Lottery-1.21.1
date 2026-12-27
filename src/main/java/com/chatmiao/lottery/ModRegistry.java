package com.chatmiao.lottery;

import com.chatmiao.lottery.block.RedeemStationBlock;
import com.chatmiao.lottery.block.ScratchTableBlock;
import com.chatmiao.lottery.block.ScratchTableBlockEntity;
import com.chatmiao.lottery.item.LotteryTerminalItem;
import com.chatmiao.lottery.item.OpBlockItem;
import com.chatmiao.lottery.item.ScratchTicketItem;
import com.chatmiao.lottery.item.VoucherItem;
import com.chatmiao.lottery.item.WinningTicketItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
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
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModRegistry {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, LotteryMod.MODID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, LotteryMod.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, LotteryMod.MODID);
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, LotteryMod.MODID);

    // ---- blocks ----
    private static BlockBehaviour.Properties stationProps(MapColor color) {
        // Effectively indestructible for non-OPs (see CommonEvents), immune to explosions and pistons.
        return BlockBehaviour.Properties.of().mapColor(color).strength(2.5F, 3600000.0F)
                .sound(SoundType.WOOD).pushReaction(PushReaction.BLOCK);
    }

    public static final RegistryObject<ScratchTableBlock> SCRATCH_TABLE =
            BLOCKS.register("scratch_table", () -> new ScratchTableBlock(stationProps(MapColor.COLOR_GREEN).noOcclusion()));
    public static final RegistryObject<RedeemStationBlock> REDEEM_STATION =
            BLOCKS.register("redeem_station", () -> new RedeemStationBlock(stationProps(MapColor.COLOR_RED).noOcclusion()
                    .lightLevel(s -> s.getValue(RedeemStationBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER ? 7 : 0)));

    public static final RegistryObject<BlockEntityType<ScratchTableBlockEntity>> SCRATCH_TABLE_BE =
            BLOCK_ENTITIES.register("scratch_table", () ->
                    BlockEntityType.Builder.of(ScratchTableBlockEntity::new, SCRATCH_TABLE.get()).build(null));

    // ---- items ----
    public static final RegistryObject<LotteryTerminalItem> LOTTERY_TERMINAL = ITEMS.register("lottery_terminal",
            () -> new LotteryTerminalItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));
    public static final RegistryObject<ScratchTicketItem> SCRATCH_TICKET = ITEMS.register("scratch_ticket",
            () -> new ScratchTicketItem(new Item.Properties().stacksTo(64)));
    public static final RegistryObject<WinningTicketItem> WINNING_TICKET = ITEMS.register("winning_ticket",
            () -> new WinningTicketItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));
    public static final RegistryObject<VoucherItem> VOUCHER = ITEMS.register("voucher",
            () -> new VoucherItem(new Item.Properties().stacksTo(64).rarity(Rarity.UNCOMMON)));
    public static final RegistryObject<OpBlockItem> SCRATCH_TABLE_ITEM = ITEMS.register("scratch_table",
            () -> new OpBlockItem(SCRATCH_TABLE.get(), new Item.Properties()));
    public static final RegistryObject<OpBlockItem> REDEEM_STATION_ITEM = ITEMS.register("redeem_station",
            () -> new OpBlockItem(REDEEM_STATION.get(), new Item.Properties().stacksTo(16)));

    // ---- creative tab ----
    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("main", () ->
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
        TABS.register(bus);
    }

    private ModRegistry() {}
}
