package com.chatmiao.lottery;

import com.chatmiao.lottery.event.CommonEvents;
import com.chatmiao.lottery.network.Network;
import com.mojang.logging.LogUtils;
import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;

/** Scratch Lottery (Michi Edition) — Fabric 26.3 main entrypoint (zero client class references). */
public class LotteryMod implements ModInitializer {
    public static final String MODID = "lottery";
    public static final Logger LOGGER = LogUtils.getLogger();

    @Override
    public void onInitialize() {
        ModRegistry.register();
        LotteryConfig.init();
        Network.registerCommon();
        CommonEvents.register();
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MODID, path);
    }
}
