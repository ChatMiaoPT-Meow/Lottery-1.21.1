package com.chatmiao.lottery.logic;

import com.chatmiao.lottery.LotteryConfig;
import com.chatmiao.lottery.data.MichiConfig;
import com.chatmiao.lottery.data.TicketType;
import com.chatmiao.lottery.data.WishAnimStyle;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Built-in ready-to-use "米池" configuration presets (直接可用的配置模版):
 * <ol>
 *   <li>{@link #CHARACTER_LIMITED} (0): 限定角色祈愿 (90硬/74软+6%/0.6%基础/50-50+捕获明光/十连4★UP)</li>
 *   <li>{@link #WEAPON_EPITOME} (1): 神铸赋形武器池 (80硬/63软+7%/0.7%基础/75-25双UP+1命定值神铸定轨)</li>
 *   <li>{@link #STARRAIL_LIGHTCONE} (2): 星穹光锥跃迁 (80硬/66软+7%/0.8%基础/75-25单UP)</li>
 *   <li>{@link #STANDARD_PERMANENT} (3): 奔行世间常驻池 (90硬/74软+6%/0.6%基础/无UP纯常驻)</li>
 *   <li>{@link #BEGINNER_DISCOUNT} (4): 初行者迎新祈愿 (十连8折/20抽上限毕业/10抽必出核心开荒礼)</li>
 * </ol>
 */
public final class MichiPresets {
    public static final int CHARACTER_LIMITED = 0;
    public static final int WEAPON_EPITOME = 1;
    public static final int STARRAIL_LIGHTCONE = 2;
    public static final int STANDARD_PERMANENT = 3;
    public static final int BEGINNER_DISCOUNT = 4;
    public static final int COUNT = 5;

    private static final String[] SLUGS = {
            "01_character_event_wish",
            "02_weapon_epitomized_path",
            "03_starrail_lightcone_warp",
            "04_standard_wanderlust_wish",
            "05_beginner_novice_wish"
    };

    public static String slug(int preset) {
        return SLUGS[Math.floorMod(preset, COUNT)];
    }

    public static String translationKey(int preset) {
        return "gui.lottery.michi.preset." + Math.floorMod(preset, COUNT);
    }

    public static String descKey(int preset) {
        return "gui.lottery.michi.preset_desc." + Math.floorMod(preset, COUNT);
    }

    /** Applies ONLY the probability, pity, UP, Radiance, Fate, discount, and optional shop rules of {@code preset}. */
    public static void applyRulesOnly(MichiConfig cfg, int preset) {
        int p = Math.floorMod(preset, COUNT);
        cfg.emptyBp = 0;
        cfg.multiCount = 10;
        cfg.costSingle = 1;
        cfg.guaranteeTier = 3;
        cfg.byproductEnabled = true;

        int unitPrice = LotteryConfig.defaultVoucherPrice();
        int baseUnit = unitPrice > 0 ? unitPrice : 160;
        cfg.shopPayMode = TicketType.SHOP_PAY_TOPUP;
        cfg.shopUnitPrice = unitPrice;
        cfg.shopCostSingle = baseUnit;
        cfg.shopCostMulti = baseUnit * 10;

        switch (p) {
            case CHARACTER_LIMITED -> {
                cfg.wishAnim = WishAnimStyle.RUNE_SEAL.id;
                cfg.autoVoucherName = "纠缠祈愿券";
                cfg.autoVoucherColor = 0xE87AC8;
                cfg.costMulti = 10;
                cfg.rate5Bp = 60;      // 0.60%
                cfg.rate4Bp = 510;     // 5.10%
                cfg.rate3Bp = 9430;    // 94.30%
                cfg.hard5 = 90;
                cfg.soft5Start = 74;
                cfg.soft5StepBp = 600; // +6.00%/pull
                cfg.up5Enabled = true;
                cfg.up5RateBp = 5000;  // 50/50
                cfg.hard4 = 10;
                cfg.soft4Start = 9;
                cfg.soft4StepBp = 5100;
                cfg.up4Enabled = true;
                cfg.up4RateBp = 5000;
                cfg.capturingRadiance = true;
                cfg.epitomizedPath = false;
                cfg.maxFatePoints = 1;
                cfg.maxPullsPerPlayer = 0;
            }
            case WEAPON_EPITOME -> {
                cfg.wishAnim = WishAnimStyle.VAULT_REEL.id;
                cfg.autoVoucherName = "纠缠祈愿券";
                cfg.autoVoucherColor = 0xE87AC8;
                cfg.costMulti = 10;
                cfg.rate5Bp = 70;      // 0.70%
                cfg.rate4Bp = 600;     // 6.00%
                cfg.rate3Bp = 9330;    // 93.30%
                cfg.hard5 = 80;
                cfg.soft5Start = 63;
                cfg.soft5StepBp = 700; // +7.00%/pull
                cfg.up5Enabled = true;
                cfg.up5RateBp = 7500;  // 75/25
                cfg.hard4 = 10;
                cfg.soft4Start = 9;
                cfg.soft4StepBp = 5400;
                cfg.up4Enabled = true;
                cfg.up4RateBp = 7500;
                cfg.capturingRadiance = false;
                cfg.epitomizedPath = true;
                cfg.maxFatePoints = 1; // 1 Fate Point (Genshin 5.0+ standard)
                cfg.maxPullsPerPlayer = 0;
            }
            case STARRAIL_LIGHTCONE -> {
                cfg.wishAnim = WishAnimStyle.CARD_DEAL.id;
                cfg.autoVoucherName = "星轨专票";
                cfg.autoVoucherColor = 0xFFD05B;
                cfg.costMulti = 10;
                cfg.rate5Bp = 80;      // 0.80%
                cfg.rate4Bp = 660;     // 6.60%
                cfg.rate3Bp = 9260;    // 92.60%
                cfg.hard5 = 80;
                cfg.soft5Start = 66;
                cfg.soft5StepBp = 700; // +7.00%/pull
                cfg.up5Enabled = true;
                cfg.up5RateBp = 7500;  // 75/25 single UP
                cfg.hard4 = 10;
                cfg.soft4Start = 9;
                cfg.soft4StepBp = 5000;
                cfg.up4Enabled = true;
                cfg.up4RateBp = 7500;
                cfg.capturingRadiance = false;
                cfg.epitomizedPath = false;
                cfg.maxFatePoints = 1;
                cfg.maxPullsPerPlayer = 0;
            }
            case STANDARD_PERMANENT -> {
                cfg.wishAnim = WishAnimStyle.RANDOM.id;
                cfg.autoVoucherName = "相遇祈愿券";
                cfg.autoVoucherColor = 0x62B6FF;
                cfg.costMulti = 10;
                cfg.rate5Bp = 60;      // 0.60%
                cfg.rate4Bp = 510;     // 5.10%
                cfg.rate3Bp = 9430;    // 94.30%
                cfg.hard5 = 90;
                cfg.soft5Start = 74;
                cfg.soft5StepBp = 600;
                cfg.up5Enabled = false;
                cfg.up5RateBp = 5000;
                cfg.hard4 = 10;
                cfg.soft4Start = 9;
                cfg.soft4StepBp = 5100;
                cfg.up4Enabled = false;
                cfg.up4RateBp = 5000;
                cfg.capturingRadiance = false;
                cfg.epitomizedPath = false;
                cfg.maxFatePoints = 1;
                cfg.maxPullsPerPlayer = 0;
            }
            case BEGINNER_DISCOUNT -> {
                cfg.wishAnim = WishAnimStyle.CARD_DEAL.id;
                cfg.autoVoucherName = "相遇祈愿券";
                cfg.autoVoucherColor = 0x62B6FF;
                cfg.costSingle = 1;
                cfg.multiCount = 10;
                cfg.costMulti = 8;     // 20% discount (8 vouchers per 10-pull)
                cfg.shopCostMulti = baseUnit * 8; // 20% discount in direct currency mode too
                cfg.rate5Bp = 60;
                cfg.rate4Bp = 510;
                cfg.rate3Bp = 9430;
                cfg.hard5 = 20;        // Guaranteed 5★ starter gift within the 20-pull cap
                cfg.soft5Start = 16;
                cfg.soft5StepBp = 2000;
                cfg.up5Enabled = true;
                cfg.up5RateBp = 10_000;
                cfg.hard4 = 10;
                cfg.soft4Start = 9;
                cfg.soft4StepBp = 5100;
                cfg.up4Enabled = true;
                cfg.up4RateBp = 10_000;
                cfg.capturingRadiance = false;
                cfg.epitomizedPath = false;
                cfg.maxFatePoints = 1;
                cfg.maxPullsPerPlayer = 20; // Closes for the player after 20 pulls
            }
        }
    }

    /** Builds a complete ready-to-play Michi banner configuration populated with themed showcase items & byproducts. */
    public static MichiConfig buildFullTemplate(int preset) {
        int p = Math.floorMod(preset, COUNT);
        MichiConfig cfg = new MichiConfig();
        applyRulesOnly(cfg, p);

        cfg.stardustItem = named(Items.AMETHYST_SHARD, "无主的星尘", ChatFormatting.AQUA, true);
        cfg.stardustCount = 15;
        cfg.starglitterItem = named(Items.ECHO_SHARD, "无主的星辉", ChatFormatting.GOLD, true);
        cfg.starglitterTier3Count = 2;
        cfg.starglitterTier4Count = 10;

        switch (p) {
            case CHARACTER_LIMITED -> {
                cfg.name = "赤月之形·限定祈愿";
                add(cfg, MichiConfig.B_5_UP, named(Items.NETHER_STAR, "★5 赤月圣遗·烬炎核心 [限定UP]", ChatFormatting.GOLD, true), 100, 1, 1);

                add(cfg, MichiConfig.B_5_STD, named(Items.TOTEM_OF_UNDYING, "★5 晨曦守护之证", ChatFormatting.GOLD, false), 20, 1, 1);
                add(cfg, MichiConfig.B_5_STD, named(Items.ELYTRA, "★5 蒲公英流风之翼", ChatFormatting.GOLD, false), 20, 1, 1);
                add(cfg, MichiConfig.B_5_STD, named(Items.ENCHANTED_GOLDEN_APPLE, "★5 七天神赐金果", ChatFormatting.GOLD, true), 20, 2, 2);
                add(cfg, MichiConfig.B_5_STD, named(Items.LODESTONE, "★5 刻晴雷楔重核", ChatFormatting.GOLD, true), 20, 1, 1);
                add(cfg, MichiConfig.B_5_STD, named(Items.HEART_OF_THE_SEA, "★5 莫娜星海真珠", ChatFormatting.GOLD, true), 20, 1, 1);

                add(cfg, MichiConfig.B_4_UP, named(Items.NETHERITE_INGOT, "★4 玄岩精炼合金 [UP]", ChatFormatting.LIGHT_PURPLE, false), 10, 1, 2);
                add(cfg, MichiConfig.B_4_UP, named(Items.DIAMOND_BLOCK, "★4 苍晶聚能方碑 [UP]", ChatFormatting.LIGHT_PURPLE, false), 10, 1, 2);
                add(cfg, MichiConfig.B_4_UP, named(Items.SHULKER_SHELL, "★4 虚空行囊甲壳 [UP]", ChatFormatting.LIGHT_PURPLE, false), 10, 2, 2);

                add(cfg, MichiConfig.B_4_STD, named(Items.DIAMOND, "★4 璀璨原钻", ChatFormatting.LIGHT_PURPLE, false), 25, 3, 6);
                add(cfg, MichiConfig.B_4_STD, named(Items.EMERALD, "★4 须弥智翠", ChatFormatting.LIGHT_PURPLE, false), 25, 6, 12);
                add(cfg, MichiConfig.B_4_STD, named(Items.GOLDEN_APPLE, "★4 赐福金苹果", ChatFormatting.LIGHT_PURPLE, false), 25, 2, 4);
                add(cfg, MichiConfig.B_4_STD, named(Items.ENDER_PEARL, "★4 渊下折跃珠", ChatFormatting.LIGHT_PURPLE, false), 25, 4, 8);

                populateBase3Star(cfg);
            }
            case WEAPON_EPITOME -> {
                cfg.name = "神铸赋形·双神兵池";
                add(cfg, MichiConfig.B_5_UP, named(Items.NETHERITE_HOE, "★5 赤月之形·破界镰刃 [UP]", ChatFormatting.GOLD, true), 50, 1, 1);
                add(cfg, MichiConfig.B_5_UP, named(Items.TRIDENT, "★5 雾切之回光·雷鸣戟 [UP]", ChatFormatting.GOLD, true), 50, 1, 1);

                add(cfg, MichiConfig.B_5_STD, named(Items.NETHERITE_SWORD, "★5 风鹰圣剑", ChatFormatting.GOLD, true), 25, 1, 1);
                add(cfg, MichiConfig.B_5_STD, named(Items.NETHERITE_AXE, "★5 狼的末路巨斧", ChatFormatting.GOLD, true), 25, 1, 1);
                add(cfg, MichiConfig.B_5_STD, named(Items.BOW, "★5 阿莫斯之弓", ChatFormatting.GOLD, true), 25, 1, 1);
                add(cfg, MichiConfig.B_5_STD, named(Items.CROSSBOW, "★5 天空之翼重弩", ChatFormatting.GOLD, true), 25, 1, 1);

                add(cfg, MichiConfig.B_4_UP, named(Items.DIAMOND_SWORD, "★4 祭礼长剑 [UP]", ChatFormatting.LIGHT_PURPLE, true), 20, 1, 1);
                add(cfg, MichiConfig.B_4_UP, named(Items.DIAMOND_PICKAXE, "★4 西风秘镐 [UP]", ChatFormatting.LIGHT_PURPLE, true), 20, 1, 1);
                add(cfg, MichiConfig.B_4_UP, named(Items.SHIELD, "★4 钟剑坚盾 [UP]", ChatFormatting.LIGHT_PURPLE, true), 20, 1, 1);

                add(cfg, MichiConfig.B_4_STD, named(Items.IRON_SWORD, "★4 匣里龙吟胚", ChatFormatting.LIGHT_PURPLE, false), 25, 1, 1);
                add(cfg, MichiConfig.B_4_STD, named(Items.DIAMOND, "★4 精锻魔矿晶簇", ChatFormatting.LIGHT_PURPLE, false), 25, 4, 6);
                add(cfg, MichiConfig.B_4_STD, named(Items.EXPERIENCE_BOTTLE, "★4 祝圣附魔灵液", ChatFormatting.LIGHT_PURPLE, false), 25, 8, 16);

                populateBase3Star(cfg);
            }
            case STARRAIL_LIGHTCONE -> {
                cfg.name = "流光定影·光锥跃迁";
                add(cfg, MichiConfig.B_5_UP, named(Items.BEACON, "★5 于夜色中·流光信标 [UP]", ChatFormatting.GOLD, true), 100, 1, 1);

                add(cfg, MichiConfig.B_5_STD, named(Items.CONDUIT, "★5 银河铁道之夜·潮涌核", ChatFormatting.GOLD, true), 34, 1, 1);
                add(cfg, MichiConfig.B_5_STD, named(Items.END_CRYSTAL, "★5 但战斗还未结束·星核", ChatFormatting.GOLD, true), 33, 1, 1);
                add(cfg, MichiConfig.B_5_STD, named(Items.DRAGON_BREATH, "★5 以世界之名·龙息瓶", ChatFormatting.GOLD, true), 33, 4, 4);

                add(cfg, MichiConfig.B_4_UP, named(Items.RECOVERY_COMPASS, "★4 星海巡航罗盘 [UP]", ChatFormatting.LIGHT_PURPLE, true), 34, 1, 1);
                add(cfg, MichiConfig.B_4_UP, named(Items.SPYGLASS, "★4 晚安与睡颜远镜 [UP]", ChatFormatting.LIGHT_PURPLE, true), 33, 1, 1);
                add(cfg, MichiConfig.B_4_UP, named(Items.CLOCK, "★4 舞！舞！舞！怀表 [UP]", ChatFormatting.LIGHT_PURPLE, true), 33, 1, 1);

                add(cfg, MichiConfig.B_4_STD, named(Items.AMETHYST_CLUSTER, "★4 漫游指南晶簇", ChatFormatting.LIGHT_PURPLE, false), 50, 4, 8);
                add(cfg, MichiConfig.B_4_STD, named(Items.DIAMOND, "★4 星琼凝晶", ChatFormatting.LIGHT_PURPLE, false), 50, 3, 5);

                populateBase3Star(cfg);
            }
            case STANDARD_PERMANENT -> {
                cfg.name = "奔行世间·常驻祈愿";
                add(cfg, MichiConfig.B_5_STD, named(Items.NETHER_STAR, "★5 天空之傲·璀璨星核", ChatFormatting.GOLD, true), 25, 1, 1);
                add(cfg, MichiConfig.B_5_STD, named(Items.ELYTRA, "★5 风神眷属滑翔翼", ChatFormatting.GOLD, true), 25, 1, 1);
                add(cfg, MichiConfig.B_5_STD, named(Items.NETHERITE_CHESTPLATE, "★5 不灭磐岩重铠", ChatFormatting.GOLD, true), 25, 1, 1);
                add(cfg, MichiConfig.B_5_STD, named(Items.TOTEM_OF_UNDYING, "★5 七七度厄真符", ChatFormatting.GOLD, false), 25, 1, 1);

                add(cfg, MichiConfig.B_4_STD, named(Items.NETHERITE_SCRAP, "★4 远古玄铁残片", ChatFormatting.LIGHT_PURPLE, false), 25, 2, 3);
                add(cfg, MichiConfig.B_4_STD, named(Items.DIAMOND, "★4 冒险家原钻", ChatFormatting.LIGHT_PURPLE, false), 25, 3, 6);
                add(cfg, MichiConfig.B_4_STD, named(Items.GOLDEN_APPLE, "★4 蒙德烤苹果金礼", ChatFormatting.LIGHT_PURPLE, false), 25, 2, 4);
                add(cfg, MichiConfig.B_4_STD, named(Items.SHULKER_SHELL, "★4 尘歌壶扩容匣壳", ChatFormatting.LIGHT_PURPLE, false), 25, 1, 2);

                populateBase3Star(cfg);
            }
            case BEGINNER_DISCOUNT -> {
                cfg.name = "初行者推荐祈愿";
                add(cfg, MichiConfig.B_5_UP, named(Items.TOTEM_OF_UNDYING, "★5 初行者守护圣像 [20抽必得]", ChatFormatting.GOLD, true), 50, 1, 1);
                add(cfg, MichiConfig.B_5_UP, named(Items.DIAMOND_CHESTPLATE, "★5 西风骑士团礼装胸甲", ChatFormatting.GOLD, true), 50, 1, 1);

                add(cfg, MichiConfig.B_4_UP, named(Items.DIAMOND_PICKAXE, "★4 诺艾尔开荒重镐 [10抽必得]", ChatFormatting.LIGHT_PURPLE, true), 50, 1, 1);
                add(cfg, MichiConfig.B_4_UP, named(Items.GOLDEN_APPLE, "★4 冒险等阶补给金果", ChatFormatting.LIGHT_PURPLE, false), 50, 4, 6);

                populateBase3Star(cfg);
            }
        }
        return cfg;
    }

    private static void populateBase3Star(MichiConfig cfg) {
        add(cfg, MichiConfig.B_3_BASE, named(Items.IRON_INGOT, "★3 精锻良铁锭", ChatFormatting.BLUE, false), 25, 4, 8);
        add(cfg, MichiConfig.B_3_BASE, named(Items.GOLD_INGOT, "★3 摩拉金铸锭", ChatFormatting.BLUE, false), 20, 3, 6);
        add(cfg, MichiConfig.B_3_BASE, named(Items.LAPIS_LAZULI, "★3 讨龙英杰青金", ChatFormatting.BLUE, false), 20, 6, 12);
        add(cfg, MichiConfig.B_3_BASE, named(Items.EXPERIENCE_BOTTLE, "★3 流浪者的经验瓶", ChatFormatting.BLUE, false), 20, 3, 6);
        add(cfg, MichiConfig.B_3_BASE, named(Items.COOKED_BEEF, "★3 甜甜花酿烤肉", ChatFormatting.BLUE, false), 15, 6, 10);
    }

    private static ItemStack named(Item item, String displayName, ChatFormatting color, boolean glint) {
        ItemStack stack = new ItemStack(item);
        stack.setHoverName(Component.literal(displayName).withStyle(s -> s.withColor(color).withItalic(false)));
        if (glint) {
            ListTag ench = new ListTag();
            ench.add(new CompoundTag());
            stack.getOrCreateTag().put("Enchantments", ench);
            stack.hideTooltipPart(ItemStack.TooltipPart.ENCHANTMENTS);
        }
        return stack;
    }

    private static void add(MichiConfig cfg, int bucket, ItemStack stack, int weight, int min, int max) {
        TicketType.PoolItem pi = new TicketType.PoolItem();
        pi.item = stack;
        pi.weight = weight;
        pi.min = min;
        pi.max = max;
        cfg.bucket(bucket).add(pi);
    }

    private MichiPresets() {}
}
