package com.servermatch.velocity.config;

import com.servermatch.common.model.MatchStrategy;
import com.servermatch.common.model.RoomStatus;
import com.servermatch.common.model.StatusMeta;
import org.slf4j.Logger;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Velocity 端不可变配置。每次 reload 生成新实例。
 */
public record MatchConfig(
        int pingIntervalSeconds,
        int pingTimeoutMs,
        int offlineThreshold,
        int syncIntervalSeconds,
        long staleThresholdMs,
        boolean debug,
        List<String> lobbyServers,
        Map<String, GroupDefinition> groups,
        List<StatusRule> statusRules,
        Map<RoomStatus, StatusMeta> statusMeta
) {

    /**
     * 从数据目录加载配置。若文件不存在则从资源中释放默认配置。
     */
    public static MatchConfig load(Path dataDirectory, Logger logger) throws IOException {
        Path configPath = dataDirectory.resolve("config.yml");

        if (!Files.exists(configPath)) {
            Files.createDirectories(dataDirectory);
            try (InputStream defaultRes = MatchConfig.class.getResourceAsStream("/config.yml")) {
                if (defaultRes == null) {
                    throw new IOException("Default config.yml not found in plugin jar resources");
                }
                Files.copy(defaultRes, configPath);
            }
            logger.info("Created default config.yml");
        }

        Map<String, Object> root;
        try (InputStream in = Files.newInputStream(configPath)) {
            root = new Yaml().load(in);
        }
        if (root == null) {
            root = Collections.emptyMap();
        }

        // ---- settings ----
        Map<String, Object> settings = mapAt(root, "settings");
        int pingInterval = intVal(settings, "ping-interval", 3);
        int pingTimeout = intVal(settings, "ping-timeout", 2000);
        int offlineThreshold = intVal(settings, "offline-threshold", 2);
        int syncInterval = intVal(settings, "sync-interval", 2);
        long staleThreshold = longVal(settings, "stale-threshold-ms", 10_000L);
        boolean debug = boolVal(settings, "debug", false);

        // ---- lobby-servers ----
        List<String> lobbies = stringListAt(root, "lobby-servers");

        // ---- groups ----
        Map<String, Object> groupsRaw = mapAt(root, "groups");
        Map<String, GroupDefinition> groups = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : groupsRaw.entrySet()) {
            String gid = entry.getKey();
            Map<String, Object> gdata = asMap(entry.getValue());
            String displayName = strVal(gdata, "display-name", gid);
            MatchStrategy strategy = parseEnum(
                    strVal(gdata, "match-strategy", "MOST_PLAYERS"),
                    MatchStrategy.class, MatchStrategy.MOST_PLAYERS, logger);

            List<Object> serversRaw = listAt(gdata, "servers");
            List<ServerEntry> servers = new ArrayList<>();
            for (Object sraw : serversRaw) {
                Map<String, Object> sdata = asMap(sraw);
                String sid = strVal(sdata, "id", "");
                if (sid.isEmpty()) {
                    logger.warn("Group '{}': skipping server entry with empty id", gid);
                    continue;
                }
                servers.add(new ServerEntry(sid, strVal(sdata, "display-name", sid)));
            }
            if (servers.isEmpty()) {
                logger.warn("Group '{}' has no valid servers, skipping", gid);
                continue;
            }
            groups.put(gid, new GroupDefinition(gid, displayName, strategy, List.copyOf(servers)));
        }
        // ---- 校验：同一 serverId 不能出现在多个 group 中 ----
        Map<String, String> seenServerIds = new HashMap<>();
        for (GroupDefinition group : groups.values()) {
            for (ServerEntry entry : group.servers()) {
                String previousGroup = seenServerIds.put(entry.id(), group.groupId());
                if (previousGroup != null) {
                    throw new IOException(String.format(
                            "Config validation failed: server '%s' appears in both group '%s' and group '%s'",
                            entry.id(), previousGroup, group.groupId()
                    ));
                }
            }
        }
        // ---- status-rules ----
        List<Object> rulesRaw = listAt(root, "status-rules");
        List<StatusRule> rules = new ArrayList<>();
        for (Object rraw : rulesRaw) {
            Map<String, Object> rdata = asMap(rraw);
            String statusStr = strVal(rdata, "status", "");
            RoomStatus status = parseEnum(statusStr, RoomStatus.class, null, logger);
            if (status == null) {
                logger.warn("Skipping status rule with invalid status: '{}'", statusStr);
                continue;
            }
            StatusRule.MatchMode mode = parseEnum(
                    strVal(rdata, "match-mode", "CONTAINS"),
                    StatusRule.MatchMode.class, StatusRule.MatchMode.CONTAINS, logger);
            String pattern = strVal(rdata, "pattern", "");
            if (pattern.isEmpty()) {
                logger.warn("Skipping status rule with empty pattern for status '{}'", status);
                continue;
            }
            boolean ignoreCase = boolVal(rdata, "ignore-case", true);
            // 在 rules.add(...) 之前增加：
            if (mode == StatusRule.MatchMode.REGEX) {
                try {
                    int flags = ignoreCase ? java.util.regex.Pattern.CASE_INSENSITIVE : 0;
                    java.util.regex.Pattern.compile(pattern, flags);
                } catch (java.util.regex.PatternSyntaxException e) {
                    throw new IOException(String.format(
                            "Config validation failed: invalid regex pattern '%s' for status '%s': %s",
                            pattern, status, e.getDescription()
                    ));
                }
            }
            rules.add(new StatusRule(status, mode, pattern, ignoreCase));
        }

        // ---- status-meta ----
        Map<String, Object> metaRaw = mapAt(root, "status-meta");
        Map<RoomStatus, StatusMeta> meta = new EnumMap<>(RoomStatus.class);
        for (RoomStatus rs : RoomStatus.values()) {
            String key = rs.name();
            if (metaRaw.containsKey(key)) {
                Map<String, Object> mdata = asMap(metaRaw.get(key));
                meta.put(rs, new StatusMeta(
                        strVal(mdata, "display-name", rs.name()),
                        boolVal(mdata, "joinable", false)
                ));
            } else {
                meta.put(rs, StatusMeta.DEFAULT);
            }
        }

        MatchConfig config = new MatchConfig(
                pingInterval, pingTimeout, offlineThreshold,
                syncInterval, staleThreshold, debug,
                List.copyOf(lobbies),
                Collections.unmodifiableMap(groups),
                List.copyOf(rules),
                Collections.unmodifiableMap(meta)
        );

        logger.info("Config loaded: {} groups, {} rules, {} lobby servers",
                groups.size(), rules.size(), lobbies.size());
        return config;
    }

    // ======================== YAML 辅助方法 ========================

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object obj) {
        if (obj instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return Collections.emptyMap();
    }

    private static Map<String, Object> mapAt(Map<String, Object> map, String key) {
        return asMap(map.get(key));
    }

    @SuppressWarnings("unchecked")
    private static List<Object> listAt(Map<String, Object> map, String key) {
        Object val = map.get(key);
        if (val instanceof List<?> list) {
            return (List<Object>) list;
        }
        return Collections.emptyList();
    }

    private static List<String> stringListAt(Map<String, Object> map, String key) {
        return listAt(map, key).stream()
                .map(Object::toString)
                .toList();
    }

    private static String strVal(Map<String, Object> map, String key, String defaultVal) {
        Object val = map.get(key);
        return val != null ? val.toString() : defaultVal;
    }

    private static int intVal(Map<String, Object> map, String key, int defaultVal) {
        Object val = map.get(key);
        if (val instanceof Number num) return num.intValue();
        if (val != null) {
            try {
                return Integer.parseInt(val.toString());
            } catch (NumberFormatException ignored) {
            }
        }
        return defaultVal;
    }

    private static long longVal(Map<String, Object> map, String key, long defaultVal) {
        Object val = map.get(key);
        if (val instanceof Number num) return num.longValue();
        if (val != null) {
            try {
                return Long.parseLong(val.toString());
            } catch (NumberFormatException ignored) {
            }
        }
        return defaultVal;
    }

    private static boolean boolVal(Map<String, Object> map, String key, boolean defaultVal) {
        Object val = map.get(key);
        if (val instanceof Boolean b) return b;
        if (val != null) return Boolean.parseBoolean(val.toString());
        return defaultVal;
    }

    private static <E extends Enum<E>> E parseEnum(
            String value, Class<E> type, E defaultVal, Logger logger) {
        if (value == null || value.isEmpty()) return defaultVal;
        try {
            return Enum.valueOf(type, value.toUpperCase().replace("-", "_"));
        } catch (IllegalArgumentException e) {
            if (logger != null && defaultVal != null) {
                logger.warn("Unknown {} value '{}', using default '{}'",
                        type.getSimpleName(), value, defaultVal);
            }
            return defaultVal;
        }
    }
}