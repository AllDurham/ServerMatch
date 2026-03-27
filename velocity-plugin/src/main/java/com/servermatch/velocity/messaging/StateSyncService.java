package com.servermatch.velocity.messaging;

import com.servermatch.common.model.ServerState;
import com.servermatch.common.model.StatusMeta;
import com.servermatch.common.protocol.MessageCodec;
import com.servermatch.common.protocol.Subchannel;
import com.servermatch.common.protocol.dto.GroupSummary;
import com.servermatch.common.protocol.dto.ServerSummary;
import com.servermatch.common.protocol.dto.StateSyncPayload;
import com.servermatch.velocity.ServerMatchVelocity;
import com.servermatch.velocity.config.GroupDefinition;
import com.servermatch.velocity.config.MatchConfig;
import com.servermatch.velocity.group.ServerGroupManager;
import com.servermatch.velocity.state.ServerStateCache;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 定时向大厅服推送 StateSync 摘要数据，供 PlaceholderAPI 使用。
 */
public class StateSyncService {

    private final ServerMatchVelocity plugin;
    private final Logger logger;
    private ScheduledExecutorService executor;

    public StateSyncService(ServerMatchVelocity plugin) {
        this.plugin = plugin;
        this.logger = plugin.logger();
    }

    public void start() {
        MatchConfig config = plugin.config();

        this.executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ServerMatch-StateSync");
            t.setDaemon(true);
            return t;
        });

        executor.scheduleAtFixedRate(
                this::sync,
                2,
                config.syncIntervalSeconds(),
                TimeUnit.SECONDS
        );

        logger.info("StateSyncService started (interval={}s, lobbies={})",
                config.syncIntervalSeconds(), config.lobbyServers());
    }

    public void stop() {
        if (executor != null && !executor.isShutdown()) {
            executor.shutdownNow();
            logger.info("StateSyncService stopped");
        }
    }

    private void sync() {
        StateSyncPayload payload = buildPayload();
        byte[] data = MessageCodec.encode(Subchannel.STATE_SYNC, payload);

        int sent = 0;
        for (String lobbyName : plugin.config().lobbyServers()) {
            Optional<RegisteredServer> optLobby = plugin.proxy().getServer(lobbyName);
            if (optLobby.isEmpty()) continue;

            RegisteredServer lobby = optLobby.get();
            // 只有大厅有在线玩家时才推送（Plugin Messaging 需要玩家载体）
            if (lobby.getPlayersConnected().isEmpty()) continue;

            // 取第一个在线玩家作为载体
            Player carrier = lobby.getPlayersConnected().iterator().next();
            carrier.getCurrentServer().ifPresent(connection ->
                    connection.sendPluginMessage(plugin.channelId(), data));
            sent++;
        }

        if (plugin.config().debug() && sent > 0) {
            logger.info("[StateSync] Pushed to {} lobby server(s), {} groups, {} servers",
                    sent, payload.groups().size(), payload.servers().size());
        }
    }

    private StateSyncPayload buildPayload() {
        ServerGroupManager gm = plugin.groupManager();
        ServerStateCache cache = plugin.stateCache();

        Map<String, GroupSummary> groupSummaries = new HashMap<>();
        Map<String, ServerSummary> serverSummaries = new HashMap<>();

        for (GroupDefinition group : gm.getAllGroups()) {
            List<ServerState> states = cache.getStates(group.groupId());

            int totalOnline = 0;
            int joinableCount = 0;

            for (ServerState state : states) {
                StatusMeta meta = gm.getStatusMeta(state.status());

                totalOnline += state.onlinePlayers();
                if (state.online() && meta.joinable()) {
                    joinableCount++;
                }

                serverSummaries.put(state.id(), new ServerSummary(
                        state.id(), state.status(), meta.displayName(),
                        state.onlinePlayers(), state.online() && meta.joinable()
                ));
            }

            groupSummaries.put(group.groupId(), new GroupSummary(
                    group.groupId(), group.displayName(),
                    totalOnline, joinableCount, states.size()
            ));
        }

        return new StateSyncPayload(groupSummaries, serverSummaries);
    }
}