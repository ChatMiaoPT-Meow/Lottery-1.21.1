package com.chatmiao.lottery;

import com.chatmiao.lottery.block.RedeemStationBlock;
import com.chatmiao.lottery.block.ScratchTableBlock;
import com.chatmiao.lottery.block.ScratchTableBlockEntity;
import com.chatmiao.lottery.item.LotteryTerminalItem;
import com.chatmiao.lottery.item.OpBlockItem;
import com.chatmiao.lottery.item.ScratchTicketItem;
import com.chatmiao.lottery.item.VoucherItem;
import com.chatmiao.lottery.item.WinTicketData;
import com.chatmiao.lottery.item.WinningTicketItem;
import com.mojang.serialization.Codec;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/** Fabric 26.3 registry definitions (components, blocks, block entities, items, creative tab). */
public final class ModRegistry {
    public static final class Reg<T> implements Supplier<T> {
        private T value;

        void bind(T v) {
            this.value = v;
        }

        @Override
        public T get() {
            if (value == null) {
                throw new IllegalStateException("ModRegistry entry accessed before ModRegistry.register()");
            }
            return value;
        }
    }

    // ---- data components ----
    public static final Reg<DataComponentType<Integer>> TICKET_TYPE = new Reg<>();
    public static final Reg<DataComponentType<Integer>> VOUCHER_TYPE = new Reg<>();
    public static final Reg<DataComponentType<WinTicketData>> WIN_TICKET = new Reg<>();

    // ---- blocks ----
    public static final Reg<ScratchTableBlock> SCRATCH_TABLE = new Reg<>();
    public static final Reg<RedeemStationBlock> REDEEM_STATION = new Reg<>();
    public static final Reg<BlockEntityType<ScratchTableBlockEntity>> SCRATCH_TABLE_BE = new Reg<>();

    // ---- items ----
    public static final Reg<LotteryTerminalItem> LOTTERY_TERMINAL = new Reg<>();
    public static final Reg<ScratchTicketItem> SCRATCH_TICKET = new Reg<>();
    public static final Reg<WinningTicketItem> WINNING_TICKET = new Reg<>();
    public static final Reg<VoucherItem> VOUCHER = new Reg<>();
    public static final Reg<OpBlockItem> SCRATCH_TABLE_ITEM = new Reg<>();
    public static final Reg<OpBlockItem> REDEEM_STATION_ITEM = new Reg<>();

    // ---- creative tab ----
    public static final Reg<CreativeModeTab> TAB = new Reg<>();

    private static boolean registered;

    private static BlockBehaviour.Properties stationProps(String name, MapColor color) {
        Identifier id = LotteryMod.id(name);
        return BlockBehaviour.Properties.of()
                .setId(ResourceKey.create(Registries.BLOCK, id))
                .mapColor(color)
                .strength(2.5F, 3600000.0F)
                .sound(SoundType.WOOD)
                .pushReaction(PushReaction.IMMOVEABLE);
    }

    private static Item.Properties itemProps(String name) {
        Identifier id = LotteryMod.id(name);
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id));
    }

    static synchronized void register() {
        if (registered) return;
        registered = true;

        TICKET_TYPE.bind(Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LotteryMod.id("ticket_type"),
                DataComponentType.<Integer>builder()
                        .persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build()));
        VOUCHER_TYPE.bind(Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LotteryMod.id("voucher_type"),
                DataComponentType.<Integer>builder()
                        .persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build()));
        WIN_TICKET.bind(Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LotteryMod.id("win_ticket"),
                DataComponentType.<WinTicketData>builder()
                        .persistent(WinTicketData.CODEC).networkSynchronized(WinTicketData.STREAM_CODEC).build()));

        SCRATCH_TABLE.bind(Registry.register(BuiltInRegistries.BLOCK, LotteryMod.id("scratch_table"),
                new ScratchTableBlock(stationProps("scratch_table", MapColor.COLOR_GREEN).noOcclusion())));
        REDEEM_STATION.bind(Registry.register(BuiltInRegistries.BLOCK, LotteryMod.id("redeem_station"),
                new RedeemStationBlock(stationProps("redeem_station", MapColor.COLOR_RED).noOcclusion()
                        .lightLevel(s -> s.getValue(RedeemStationBlock.HALF) == DoubleBlockHalf.UPPER ? 7 : 0))));

        SCRATCH_TABLE_BE.bind(Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LotteryMod.id("scratch_table"),
                FabricBlockEntityTypeBuilder.create(ScratchTableBlockEntity::new, SCRATCH_TABLE.get()).build()));

        LOTTERY_TERMINAL.bind(Registry.register(BuiltInRegistries.ITEM, LotteryMod.id("lottery_terminal"),
                new LotteryTerminalItem(itemProps("lottery_terminal").stacksTo(1).rarity(Rarity.EPIC))));
        SCRATCH_TICKET.bind(Registry.register(BuiltInRegistries.ITEM, LotteryMod.id("scratch_ticket"),
                new ScratchTicketItem(itemProps("scratch_ticket").stacksTo(64))));
        WINNING_TICKET.bind(Registry.register(BuiltInRegistries.ITEM, LotteryMod.id("winning_ticket"),
                new WinningTicketItem(itemProps("winning_ticket").stacksTo(1).rarity(Rarity.RARE))));
        VOUCHER.bind(Registry.register(BuiltInRegistries.ITEM, LotteryMod.id("voucher"),
                new VoucherItem(itemProps("voucher").stacksTo(64).rarity(Rarity.UNCOMMON))));
        SCRATCH_TABLE_ITEM.bind(Registry.register(BuiltInRegistries.ITEM, LotteryMod.id("scratch_table"),
                new OpBlockItem(SCRATCH_TABLE.get(), itemProps("scratch_table").useBlockDescriptionPrefix())));
        REDEEM_STATION_ITEM.bind(Registry.register(BuiltInRegistries.ITEM, LotteryMod.id("redeem_station"),
                new OpBlockItem(REDEEM_STATION.get(), itemProps("redeem_station").useBlockDescriptionPrefix().stacksTo(16))));

        TAB.bind(Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, LotteryMod.id("main"),
                FabricCreativeModeTab.builder()
                        .title(Component.translatable("itemGroup.lottery"))
                        .icon(() -> new ItemStack(SCRATCH_TICKET.get()))
                        .displayItems((params, out) -> {
                            out.accept(LOTTERY_TERMINAL.get());
                            out.accept(SCRATCH_TABLE_ITEM.get());
                            out.accept(REDEEM_STATION_ITEM.get());
                        })
                        .build()));
    }

    private ModRegistry() {}
}
