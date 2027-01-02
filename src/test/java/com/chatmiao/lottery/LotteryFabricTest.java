package com.chatmiao.lottery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.chatmiao.lottery.compat.ShopCompat;
import com.chatmiao.lottery.data.PityState;
import com.chatmiao.lottery.data.PityTrack;
import com.chatmiao.lottery.event.CommonEvents;
import com.chatmiao.lottery.network.Network;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Dedicated-server safety, soft-dep isolation, fabric.mod.json, i18n parity, and core logic tests for Lottery 26.3 Fabric. */
class LotteryFabricTest {

    @Test
    void serverAndCommonClassesHaveNoClientOrSkijaReferences() throws IOException {
        List<String> forbidden = List.of(
                "io/github/humbleui/skija",
                "com/atom/lib/",
                "net/minecraft/client/",
                "net/fabricmc/fabric/api/client/",
                "com/chatmiao/lottery/client/"
        );
        for (Class<?> cls : List.of(
                LotteryMod.class,
                ModRegistry.class,
                LotteryConfig.class,
                Network.class,
                CommonEvents.class,
                ShopCompat.class)) {
            try (InputStream in = cls.getResourceAsStream(cls.getSimpleName() + ".class")) {
                assertNotNull(in, cls.getSimpleName() + ".class should be readable from classpath");
                String bytecode = new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
                for (String token : forbidden) {
                    assertFalse(bytecode.contains(token),
                            "Dedicated server safety violated: " + cls.getSimpleName() + " references " + token);
                }
            }
        }
    }

    @Test
    void shopCompatIsSoftDependencyIsolatedWithoutModuleShop() throws IOException {
        try (InputStream in = ShopCompat.class.getResourceAsStream("ShopCompat.class")) {
            assertNotNull(in);
            String bytecode = new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
            assertFalse(bytecode.contains("cn/autoforged/module_shop/"),
                    "ShopCompat must never directly reference cn.autoforged.module_shop.* classes");
        }
        ShopCompat.setTestBackend(null);
        assertFalse(ShopCompat.isLoaded());
        UUID dummy = UUID.fromString("00000000-0000-0000-0000-000000000001");
        assertEquals(0L, ShopCompat.balance(dummy));
        assertEquals(ShopCompat.DEFAULT_CURRENCY, ShopCompat.currencyName(dummy));
        assertFalse(ShopCompat.takeCurrency(dummy, 100L, "test").ok());
    }

    @Test
    void fabricModJsonEnforcesSoftDependencyOnModuleShop() throws IOException {
        try (InputStream in = LotteryFabricTest.class.getResourceAsStream("/fabric.mod.json")) {
            assertNotNull(in, "Missing fabric.mod.json");
            JsonObject meta = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            assertEquals("lottery", meta.get("id").getAsString());
            assertEquals("0.6.0-michi-beta.1", meta.get("version").getAsString());
            assertEquals("lottery.accesswidener", meta.get("accessWidener").getAsString());
            JsonObject depends = meta.getAsJsonObject("depends");
            assertFalse(depends.has("module_shop"), "module_shop must be soft-dep (suggests), NOT depends");
            assertFalse(depends.has("atomlib"), "atomlib must be recommends (client-only), NOT hard server depends");
            assertTrue(meta.getAsJsonObject("suggests").has("module_shop"));
            assertTrue(meta.getAsJsonObject("recommends").has("atomlib"));
        }
    }

    @Test
    void langFilesHaveExactOneToOneKeyParity() throws IOException {
        JsonObject zh = readLang("/assets/lottery/lang/zh_cn.json");
        JsonObject en = readLang("/assets/lottery/lang/en_us.json");
        Set<String> zhKeys = new TreeSet<>(zh.keySet());
        Set<String> enKeys = new TreeSet<>(en.keySet());
        Set<String> missingInEn = zhKeys.stream().filter(k -> !enKeys.contains(k)).collect(Collectors.toSet());
        Set<String> missingInZh = enKeys.stream().filter(k -> !zhKeys.contains(k)).collect(Collectors.toSet());
        assertTrue(missingInEn.isEmpty(), "Keys missing in en_us.json: " + missingInEn);
        assertTrue(missingInZh.isEmpty(), "Keys missing in zh_cn.json: " + missingInZh);
        assertTrue(zhKeys.size() >= 500, "Expected full lottery translation catalog");
        for (String key : zhKeys) {
            JsonElement zv = zh.get(key);
            JsonElement ev = en.get(key);
            assertFalse(zv.getAsString().isBlank(), "Blank zh_cn value for " + key);
            assertFalse(ev.getAsString().isBlank(), "Blank en_us value for " + key);
        }
    }

    @Test
    void configDefaultsAndPityStateRoundTrip() {
        assertEquals(2, LotteryConfig.opLevel());
        assertEquals(1000, LotteryConfig.maxGenerate());
        assertEquals(30, LotteryConfig.numberRange());
        assertEquals(64.0D, LotteryConfig.useDistanceSqr());
        assertTrue(LotteryConfig.shopMailFallback());
        assertEquals(160, LotteryConfig.defaultVoucherPrice());

        PityState state = new PityState();
        state.setCount(0, 73);
        state.setPending(0, true);
        state.radianceStreak = 2;
        state.fateTargetIndex = 1;
        state.fatePoints = 1;
        state.totalPulls = 90;
        PityState copy = state.copy();
        assertEquals(73, copy.count(0));
        assertTrue(copy.pending(0));
        assertEquals(2, copy.radianceStreak);
        assertEquals(1, copy.fateTargetIndex);
        assertEquals(1, copy.fatePoints);
        assertEquals(90, copy.totalPulls);

        PityState restored = PityState.load(state.save());
        assertEquals(73, restored.count(0));
        assertTrue(restored.pending(0));
        assertEquals(2, restored.radianceStreak);
        assertEquals(1, restored.fateTargetIndex);
        assertEquals(1, restored.fatePoints);
        assertEquals(90, restored.totalPulls);

        PityTrack track = new PityTrack();
        track.hardCount = 90;
        track.softStart = 74;
        track.softStep = 0.06D;
        assertTrue(track.countActive());
        assertTrue(track.softActive());
    }

    private static JsonObject readLang(String resourcePath) throws IOException {
        try (InputStream in = LotteryFabricTest.class.getResourceAsStream(resourcePath)) {
            assertNotNull(in, "Missing resource: " + resourcePath);
            return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
