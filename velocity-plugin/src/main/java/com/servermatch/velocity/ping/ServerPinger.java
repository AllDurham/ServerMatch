package com.servermatch.velocity.ping;

import com.servermatch.common.model.RoomStatus;
import com.servermatch.common.model.ServerState;
import com.servermatch.common.util.TextSanitizer;
import com.servermatch.velocity.ServerMatchVelocity;
import com.servermatch.velocity.config.MatchConfig;
import com.servermatch.velocity.config.ServerEntry;
import com.servermatch.velocity.group.ServerGroupManager;
import com.servermatch.velocity.state.ServerStateCache;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerPing;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.slf4j.Logger;

import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 定时 Ping 所有已配置的后端服务器，解析 MOTD 并更新状态缓存。
 */
public class ServerPinger {

    private final ServerMatchVelocity plugin;
    private final Logger logger;
    private final MatchConfig config;
    private final ServerGroupManager groupManager;
    private final ServerStateCache stateCache;
    private final MotdStatusParser motdParser;

    private ScheduledExecutorService executor;
    // 新增字段（在 executor 下方）：
    private volatile long currentGeneration = 0;
    // 新增字段：
    private final Set<String> warnedUnregistered = ConcurrentHashMap.newKeySet();

    public ServerPinger(ServerMatchVelocity plugin) {
        this.plugin = plugin;
        this.logger = plugin.logger();
        this.config = plugin.config();
        this.groupManager = plugin.groupManager();
        this.stateCache = plugin.stateCache();
        this.motdParser = plugin.motdParser();
    }

    public void start() {
        this.executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ServerMatch-Pinger");
            t.setDaemon(true);
            return t;
        });

        executor.scheduleAtFixedRate(
                this::pingAll,
                1,
                config.pingIntervalSeconds(),
                TimeUnit.SECONDS
        );

        logger.info("ServerPinger started (interval={}s, timeout={}ms)",
                config.pingIntervalSeconds(), config.pingTimeoutMs());
    }

    public void stop() {
        if (executor != null && !executor.isShutdown()) {
            executor.shutdownNow();
            logger.info("ServerPinger stopped");
        }
    }


    // pingAll() 替换为：
    private void pingAll() {
        long gen = ++currentGeneration;
        for (var group : groupManager.getAllGroups()) {
            for (ServerEntry entry : group.servers()) {
                pingServer(entry, group.groupId(), gen);
            }
        }
    }

    // pingServer 签名增加 gen 参数：
    private void pingServer(ServerEntry entry, String groupId, long generation) {
        Optional<RegisteredServer> optServer = plugin.proxy().getServer(entry.id());

        if (optServer.isEmpty()) {
            handleUnregisteredServer(entry, groupId);
            return;
        }

        RegisteredServer server = optServer.get();

        server.ping()
                .orTimeout(config.pingTimeoutMs(), TimeUnit.MILLISECONDS)
                .whenComplete((ping, throwable) -> {
                    if (generation != currentGeneration) {
                        // 本轮已过期，新一轮已经开始，丢弃本次结果
                        return;
                    }
                    if (throwable != null) {
                        handlePingFailure(entry, groupId, throwable);
                    } else {
                        handlePingSuccess(entry, groupId, ping);
                    }
                });
    }

    private void handlePingSuccess(ServerEntry entry, String groupId, ServerPing ping) {
        // MOTD 解析
        String rawMotd = "";
        String strippedMotd = "";
        if (ping.getDescriptionComponent() != null) {
            rawMotd = LegacyComponentSerializer.legacySection()
                    .serialize(ping.getDescriptionComponent());
            strippedMotd = PlainTextComponentSerializer.plainText()
                    .serialize(ping.getDescriptionComponent());
            strippedMotd = TextSanitizer.strip(strippedMotd);
        }

        RoomStatus status = motdParser.parse(strippedMotd);

        // 玩家数
        int onlinePlayers = 0;
        int maxPlayers = -1;
        if (ping.getPlayers().isPresent()) {
            ServerPing.Players players = ping.getPlayers().get();
            onlinePlayers = players.getOnline();
            maxPlayers = players.getMax();
        }

        ServerState newState = new ServerState(
                entry.id(), entry.displayName(), groupId,
                status, onlinePlayers, maxPlayers,
                true, rawMotd, strippedMotd,
                0, System.currentTimeMillis()
        );

        stateCache.updateState(newState);

        if (config.debug()) {
            logger.info("[Ping] {} → status={}, players={}/{}, motd='{}'",
                    entry.id(), status, onlinePlayers, maxPlayers, strippedMotd);
        }
    }

    private void handlePingFailure(ServerEntry entry, String groupId, Throwable throwable) {
        int newFailCount = stateCache.incrementFailCount(entry.id());
        if (newFailCount < 0) {
            // 缓存中不存在该服务器，不应发生
            return;
        }

        if (newFailCount >= config.offlineThreshold()) {
            stateCache.markOffline(entry.id(), newFailCount);
            if (config.debug()) {
                logger.info("[Ping] {} → OFFLINE (failCount={}, threshold={})",
                        entry.id(), newFailCount, config.offlineThreshold());
            }
        } else {
            if (config.debug()) {
                logger.info("[Ping] {} → fail {}/{}: {}",
                        entry.id(), newFailCount, config.offlineThreshold(),
                        throwable.getMessage());
            }
        }
    }
    // 新增方法：
    private void handleUnregisteredServer(ServerEntry entry, String groupId) {
        // 只警告一次，不每轮刷屏
        if (warnedUnregistered.add(entry.id())) {
            logger.warn("Server '{}' (group '{}') not registered in Velocity — marked OFFLINE. " +
                    "This warning will not repeat.", entry.id(), groupId);
        }
        stateCache.markOffline(entry.id(), config.offlineThreshold());
    }
}