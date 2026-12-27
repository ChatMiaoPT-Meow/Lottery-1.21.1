package com.chatmiao.lottery.logic;

import com.chatmiao.lottery.LotteryMod;
import com.chatmiao.lottery.data.MichiConfig;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Manages JSON template files inside {@code <world>/lottery/templates/*.json}.
 * On server start, ensures all 5 built-in Michi preset templates are materialized on disk so operators can
 * inspect, tweak in a text editor, share across servers, or import them directly from {@code RewardConfiguratorScreen}.
 */
public final class TemplateStorage {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public static Path dir(MinecraftServer server) {
        Path p = server.getWorldPath(LevelResource.ROOT).resolve("lottery").resolve("templates");
        try {
            Files.createDirectories(p);
        } catch (IOException e) {
            LotteryMod.LOGGER.error("Failed to create lottery templates directory", e);
        }
        return p;
    }

    /** Materializes the 5 built-in Michi JSON templates into {@code <world>/lottery/templates/} if absent. */
    public static void ensureDefaults(MinecraftServer server) {
        Path d = dir(server);
        for (int i = 0; i < MichiPresets.COUNT; i++) {
            Path target = d.resolve(MichiPresets.slug(i) + ".json");
            if (Files.exists(target)) continue;
            try {
                MichiConfig cfg = MichiPresets.buildFullTemplate(i);
                Files.writeString(target, GSON.toJson(cfg.toJson()), StandardCharsets.UTF_8);
            } catch (Exception e) {
                LotteryMod.LOGGER.error("Failed to write default Michi template {}", target.getFileName(), e);
            }
        }
    }

    /** Lists template basenames (without {@code .json}) sorted alphabetically. */
    public static List<String> listTemplates(MinecraftServer server) {
        Path d = dir(server);
        if (!Files.isDirectory(d)) return List.of();
        List<String> names = new ArrayList<>();
        try (Stream<Path> stream = Files.list(d)) {
            stream.filter(Files::isRegularFile)
                    .map(p -> p.getFileName().toString())
                    .filter(fn -> fn.toLowerCase(Locale.ROOT).endsWith(".json"))
                    .map(fn -> fn.substring(0, fn.length() - 5))
                    .forEach(names::add);
        } catch (IOException e) {
            LotteryMod.LOGGER.error("Failed to list lottery templates", e);
        }
        Collections.sort(names);
        return names;
    }

    /** Saves {@code config} to {@code <world>/lottery/templates/<safeFileName>.json} and returns the saved stem. */
    public static String exportTemplate(MinecraftServer server, String requestedName, MichiConfig config) {
        String raw = (requestedName == null || requestedName.isBlank()) ? config.name : requestedName;
        String safe = raw.strip().replaceAll("[\\\\/:*?\"<>|\\s]+", "_");
        if (safe.length() > 48) safe = safe.substring(0, 48);
        if (safe.isEmpty()) safe = "michi_template";
        Path target = dir(server).resolve(safe + ".json");
        try {
            String json = GSON.toJson(config.toJson());
            Files.writeString(target, json, StandardCharsets.UTF_8);
            return safe;
        } catch (Exception e) {
            LotteryMod.LOGGER.error("Failed to export Michi template {}", safe, e);
            return null;
        }
    }

    /** Loads {@code <world>/lottery/templates/<stem>.json}, or {@code null} if missing/invalid. */
    public static MichiConfig importTemplate(MinecraftServer server, String stem) {
        if (stem == null || stem.isBlank()) return null;
        String safe = stem.strip().replaceAll("[\\\\/:*?\"<>|]+", "");
        if (safe.endsWith(".json")) safe = safe.substring(0, safe.length() - 5);
        Path target = dir(server).resolve(safe + ".json").normalize();
        if (!target.startsWith(dir(server).normalize()) || !Files.isRegularFile(target)) return null;
        try {
            String raw = Files.readString(target, StandardCharsets.UTF_8);
            JsonObject obj = JsonParser.parseString(raw).getAsJsonObject();
            return MichiConfig.fromJson(obj);
        } catch (Exception e) {
            LotteryMod.LOGGER.error("Failed to import Michi template {}", safe, e);
            return null;
        }
    }

    private TemplateStorage() {}
}
