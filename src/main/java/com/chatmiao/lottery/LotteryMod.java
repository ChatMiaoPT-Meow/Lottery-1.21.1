package com.chatmiao.lottery;

import com.chatmiao.lottery.client.shop.ShopClientCompat;
import com.chatmiao.lottery.network.Network;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

@Mod(LotteryMod.MODID)
public class LotteryMod {
    public static final String MODID = "lottery";
    public static final Logger LOGGER = LogUtils.getLogger();

    public LotteryMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModRegistry.register(modBus);
        Network.register();
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, LotteryConfig.SPEC);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ShopClientCompat.init(modBus);
        }
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(MODID, path);
    }
}
