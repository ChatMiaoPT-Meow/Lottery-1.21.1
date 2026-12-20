package com.chatmiao.lottery;

import com.mojang.logging.LogUtils;
import com.chatmiao.lottery.client.shop.ShopClientCompat;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;

@Mod(LotteryMod.MODID)
public class LotteryMod {
    public static final String MODID = "lottery";
    public static final Logger LOGGER = LogUtils.getLogger();

    public LotteryMod(IEventBus modBus, ModContainer container) {
        ModRegistry.register(modBus);
        container.registerConfig(ModConfig.Type.SYNCED, LotteryConfig.SPEC);
        if (FMLEnvironment.getDist() == Dist.CLIENT) {
            ShopClientCompat.init(modBus);
        }
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MODID, path);
    }
}
