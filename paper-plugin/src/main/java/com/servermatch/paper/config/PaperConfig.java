package com.servermatch.paper.config;

import com.servermatch.common.model.ActionResultType;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Paper 端不可变配置。每次 reload 生成新实例。
 */
public record PaperConfig(
        String prefix,
        Map<String, String> messages,
        Map<String, String> resultMessages,
        long actionCooldownMs,
        long guiCooldownMs,
        long requestTimeoutMs,
        boolean debug,
        GuiConfig gui
) {

    /**
     * 按 ActionResultType 获取结果消息，找不到时返回 type.name()。
     */
    public String resultMessage(ActionResultType type) {
        return resultMessages.getOrDefault(type.name(), type.name());
    }

    public static PaperConfig load(JavaPlugin plugin) {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        FileConfiguration fc = plugin.getConfig();
        Logger logger = plugin.getLogger();

        boolean debug = fc.getBoolean("settings.debug", false);

        // ---- result-messages ----
        Map<String, String> resultMessages = new HashMap<>();
        ConfigurationSection rmSection = fc.getConfigurationSection("result-messages");
        if (rmSection != null) {
            for (String key : rmSection.getKeys(false)) {
                resultMessages.put(key, color(rmSection.getString(key, "")));
            }
        }

        // ---- messages ----
        String prefix = color(fc.getString("messages.prefix", "&8[&b房间匹配&8] "));
        Map<String, String> messages = new HashMap<>();
        ConfigurationSection msgSection = fc.getConfigurationSection("messages");
        if (msgSection != null) {
            for (String key : msgSection.getKeys(false)) {
                messages.put(key, color(msgSection.getString(key, "")));
            }
        }

        // ---- cooldown ----
        long actionCd = fc.getLong("cooldown.action-cooldown-ms", 2000);
        long guiCd = fc.getLong("cooldown.gui-cooldown-ms", 1000);
        long reqTimeout = fc.getLong("cooldown.request-timeout-ms", 5000);

        // ---- gui ----
        GuiConfig gui = loadGui(fc, logger);

        logger.info("PaperConfig loaded");
        return new PaperConfig(prefix, messages, resultMessages, actionCd, guiCd, reqTimeout, debug, gui);
    }

    /**
     * 获取消息文本，找不到时返回 key 本身。
     */
    public String message(String key) {
        return messages.getOrDefault(key, key);
    }

    /**
     * 获取带前缀的消息文本。
     */
    public String prefixed(String key) {
        return prefix + message(key);
    }

    // ======================== GUI 配置 ========================

    public record GuiConfig(
            String title,
            int rows,
            Map<String, ItemTemplate> roomItems,
            ItemTemplate quickMatchButton,
            int quickMatchSlot,
            boolean quickMatchEnabled,
            ItemTemplate filler,
            boolean fillerEnabled
    ) {
    }

    public record ItemTemplate(
            Material material,
            String name,
            List<String> lore
    ) {
    }

    private static GuiConfig loadGui(FileConfiguration fc, Logger logger) {
        String title = color(fc.getString("gui.title", "&0房间列表"));
        int rows = fc.getInt("gui.rows", 6);
        if (rows < 1 || rows > 6) {
            logger.warning("gui.rows must be 1-6, using 6");
            rows = 6;
        }

        // room items
        Map<String, ItemTemplate> roomItems = new HashMap<>();
        for (String category : List.of("joinable", "not-joinable", "offline", "unknown")) {
            roomItems.put(category, loadItemTemplate(fc, "gui.room-items." + category, logger));
        }

        // quick match button
        boolean qmEnabled = fc.getBoolean("gui.quick-match-button.enabled", true);
        int qmSlot = fc.getInt("gui.quick-match-button.slot", 49);
        ItemTemplate qmItem = loadItemTemplate(fc, "gui.quick-match-button", logger);

        // filler
        boolean fillerEnabled = fc.getBoolean("gui.filler.enabled", true);
        ItemTemplate fillerItem = loadItemTemplate(fc, "gui.filler", logger);

        return new GuiConfig(title, rows, roomItems, qmItem, qmSlot, qmEnabled,
                fillerItem, fillerEnabled);
    }

    private static ItemTemplate loadItemTemplate(FileConfiguration fc, String path, Logger logger) {
        String matStr = fc.getString(path + ".material", "STONE");
        Material mat;
        try {
            mat = Material.valueOf(matStr.toUpperCase());
        } catch (IllegalArgumentException e) {
            logger.warning("Unknown material '" + matStr + "' at " + path + ", using STONE");
            mat = Material.STONE;
        }

        String name = color(fc.getString(path + ".name", " "));
        List<String> lore = fc.getStringList(path + ".lore").stream()
                .map(PaperConfig::color)
                .toList();

        return new ItemTemplate(mat, name, lore);
    }

    private static String color(String text) {
        if (text == null) return "";
        return text.replace('&', '§');
    }
}