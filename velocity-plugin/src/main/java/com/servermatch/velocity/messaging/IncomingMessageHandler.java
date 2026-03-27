package com.servermatch.velocity.messaging;

import com.servermatch.common.model.ActionResultType;
import com.servermatch.common.model.MatchStrategy;
import com.servermatch.common.model.ServerState;
import com.servermatch.common.model.StatusMeta;
import com.servermatch.common.protocol.MessageCodec;
import com.servermatch.common.protocol.ProtocolConstants;
import com.servermatch.common.protocol.Subchannel;
import com.servermatch.common.protocol.dto.ActionResultResponse;
import com.servermatch.common.protocol.dto.GroupStateResponse;
import com.servermatch.common.protocol.dto.JoinServerRequest;
import com.servermatch.common.protocol.dto.QueryGroupRequest;
import com.servermatch.common.protocol.dto.QuickMatchRequest;
import com.servermatch.common.protocol.dto.ServerDetail;
import com.servermatch.velocity.ServerMatchVelocity;
import com.servermatch.velocity.config.GroupDefinition;
import com.servermatch.velocity.config.MatchConfig;
import com.servermatch.velocity.group.ServerGroupManager;
import com.servermatch.velocity.state.ServerStateCache;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.ChannelMessageSource;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 处理来自 Paper 大厅端的 Plugin Messaging 请求。
 */
public class IncomingMessageHandler {

    private final ServerMatchVelocity plugin;
    private final Logger logger;

    public IncomingMessageHandler(ServerMatchVelocity plugin) {
        this.plugin = plugin;
        this.logger = plugin.logger();
    }

    @Subscribe
    public void onPluginMessage(PluginMessageEvent event) {
        if (!event.getIdentifier().equals(plugin.channelId())) {

            // 阻止消息被转发到后端服务器
            event.setResult(PluginMessageEvent.ForwardResult.handled());

            // 消息来源必须是 ServerConnection（子服发来的）
            ChannelMessageSource source = event.getSource();
            if (!(source instanceof ServerConnection connection)) {
                return;
            }

            MessageCodec.DecodedMessage decoded;
            try {
                decoded = MessageCodec.decode(event.getData());
            } catch (IOException e) {
                logger.warn("Failed to decode plugin message: {}", e.getMessage());
                return;
            }

            if (plugin.config().debug()) {
                logger.info("[MSG IN] subchannel={}, from={}",
                        decoded.subchannel(), connection.getServerInfo().getName());
            }
            if (!isFromLobby(connection)) {
                logger.warn("Rejected plugin message from non-lobby server: {}",
                        connection.getServerInfo().getName());
                return;
            }
            switch (decoded.subchannel()) {
                case QUERY_GROUP -> handleQueryGroup(decoded, connection);
                case QUICK_MATCH -> handleQuickMatch(decoded, connection);
                case JOIN_SERVER -> handleJoinServer(decoded, connection);
                default -> logger.warn("Unexpected subchannel from Paper: {}", decoded.subchannel());
            }
        }
    }
    // ======================== QUERY_GROUP ========================

    private void handleQueryGroup (MessageCodec.DecodedMessage decoded, ServerConnection source){
        QueryGroupRequest request = decoded.parsePayload(QueryGroupRequest.class);

        ServerGroupManager gm = plugin.groupManager();
        GroupDefinition group = gm.getGroup(request.groupId());

        if (group == null) {
            // 组不存在，返回空列表而非错误（GUI 会展示"无房间"）
            sendResponse(source, Subchannel.GROUP_STATE,
                    new GroupStateResponse(request.requestId(), request.groupId(), "未知", List.of()));
            return;
        }

        List<ServerDetail> details = buildServerDetails(request.groupId());

        sendResponse(source, Subchannel.GROUP_STATE,
                new GroupStateResponse(request.requestId(), request.groupId(),
                        group.displayName(), details));
    }

    // ======================== QUICK_MATCH ========================

    private void handleQuickMatch (MessageCodec.DecodedMessage decoded, ServerConnection source){
        QuickMatchRequest request = decoded.parsePayload(QuickMatchRequest.class);

        if (!isPlayerOnSource(request.playerUuid(), source)) {
            logger.warn("JoinServer rejected: player {} not on source server {}",
                    request.playerUuid(), source.getServerInfo().getName());
            sendActionResult(source, request.requestId(),
                    ActionResultType.INTERNAL_ERROR, null, null,
                    "Player not on requesting server");
            return;
        }
        ServerGroupManager gm = plugin.groupManager();
        GroupDefinition group = gm.getGroup(request.groupId());

        if (group == null) {
            sendActionResult(source, request.requestId(),
                    ActionResultType.GROUP_NOT_FOUND, null, null,
                    "Group not found: " + request.groupId());
            return;
        }

        // 查找玩家
        Optional<Player> optPlayer = plugin.proxy().getPlayer(request.playerUuid());
        if (optPlayer.isEmpty()) {
            // 玩家已离线，无需响应
            return;
        }
        Player player = optPlayer.get();

        // 执行匹配
        MatchConfig config = plugin.config();
        List<ServerState> states = plugin.stateCache().getStates(request.groupId());
        Optional<ServerState> best = plugin.matchEngine().match(
                states, group.strategy(), config.statusMeta(), config.staleThresholdMs());

        if (best.isEmpty()) {
            sendActionResult(source, request.requestId(),
                    ActionResultType.NO_ROOM, null, null,
                    "No available room in group: " + request.groupId());
            return;
        }

        ServerState target = best.get();
        Optional<RegisteredServer> optServer = plugin.proxy().getServer(target.id());
        if (optServer.isEmpty()) {
            sendActionResult(source, request.requestId(),
                    ActionResultType.SERVER_NOT_FOUND, target.id(), target.displayName(),
                    "Server not registered: " + target.id());
            return;
        }

        // 执行转服
        // 注意：成功转服后玩家离开 source 服务器，
        // 此 sendActionResult 不保证送达。
        // Paper 端通过 PlayerQuitEvent + timeout 双保险清理 pending。
        plugin.transferExecutor().transfer(player, optServer.get())
                .thenAccept(resultType -> sendActionResult(source, request.requestId(),
                        resultType, target.id(), target.displayName(), null));
    }

    // ======================== JOIN_SERVER ========================

    private void handleJoinServer (MessageCodec.DecodedMessage decoded, ServerConnection source){
        JoinServerRequest request = decoded.parsePayload(JoinServerRequest.class);

        if (!isPlayerOnSource(request.playerUuid(), source)) {
            logger.warn("JoinServer rejected: player {} not on source server {}",
                    request.playerUuid(), source.getServerInfo().getName());
            sendActionResult(source, request.requestId(),
                    ActionResultType.INTERNAL_ERROR, null, null,
                    "Player not on requesting server");
            return;
        }
        // 查找玩家
        Optional<Player> optPlayer = plugin.proxy().getPlayer(request.playerUuid());
        if (optPlayer.isEmpty()) {
            return;
        }
        Player player = optPlayer.get();

        // 查找服务器状态
        ServerStateCache cache = plugin.stateCache();
        ServerState state = cache.getState(request.serverId());

        if (state == null) {
            sendActionResult(source, request.requestId(),
                    ActionResultType.SERVER_NOT_FOUND, request.serverId(), null,
                    "Server not found: " + request.serverId());
            return;
        }

        // 检查是否可加入
        if (!state.online()) {
            sendActionResult(source, request.requestId(),
                    ActionResultType.NOT_JOINABLE, state.id(), state.displayName(),
                    "Server is offline");
            return;
        }

        ServerGroupManager gm = plugin.groupManager();
        if (!gm.isJoinable(state.status())) {
            StatusMeta meta = gm.getStatusMeta(state.status());
            sendActionResult(source, request.requestId(),
                    ActionResultType.NOT_JOINABLE, state.id(), state.displayName(),
                    "Status: " + meta.displayName());
            return;
        }

        // 查找注册服务器
        Optional<RegisteredServer> optServer = plugin.proxy().getServer(request.serverId());

        // 在 gm.isJoinable(state.status()) 校验通过之后增加：
        boolean stale = state.lastUpdatedAt() == 0L
                || (System.currentTimeMillis() - state.lastUpdatedAt()) > plugin.config().staleThresholdMs();

// 将转服调用改为携带 stale 提示：
        String staleWarning = stale ? "数据可能过期，实际状态以服务器为准" : null;

        plugin.transferExecutor().transfer(player, optServer.get())
                .thenAccept(resultType -> {
                    // 成功时若 stale 则将警告追加到 reason
                    String reason = (resultType == ActionResultType.SUCCESS && staleWarning != null)
                            ? staleWarning : null;
                    sendActionResult(source, request.requestId(),
                            resultType, state.id(), state.displayName(), reason);
                });

        if (optServer.isEmpty()) {
            sendActionResult(source, request.requestId(),
                    ActionResultType.SERVER_NOT_FOUND, request.serverId(), state.displayName(),
                    "Server not registered in Velocity");
            return;
        }

        // 执行转服
        // 注意：成功转服后玩家离开 source 服务器，
        // 此 sendActionResult 不保证送达。
        // Paper 端通过 PlayerQuitEvent + timeout 双保险清理 pending。
        plugin.transferExecutor().transfer(player, optServer.get())
                .thenAccept(resultType -> sendActionResult(source, request.requestId(),
                        resultType, state.id(), state.displayName(), null));
    }

    // ======================== 辅助方法 ========================

    private List<ServerDetail> buildServerDetails (String groupId){
        ServerStateCache cache = plugin.stateCache();
        ServerGroupManager gm = plugin.groupManager();
        MatchConfig config = plugin.config();
        long now = System.currentTimeMillis();

        List<ServerState> states = cache.getStates(groupId);
        List<ServerDetail> details = new ArrayList<>(states.size());

        for (ServerState s : states) {
            StatusMeta meta = gm.getStatusMeta(s.status());
            boolean stale = s.lastUpdatedAt() == 0L
                    || (now - s.lastUpdatedAt()) > config.staleThresholdMs();

            details.add(new ServerDetail(
                    s.id(), s.displayName(), s.status(),
                    meta.displayName(), meta.joinable() && s.online() && !stale,
                    s.onlinePlayers(), s.maxPlayers(), stale, s.lastUpdatedAt()
            ));
        }
        return details;
    }

    private void sendActionResult (ServerConnection source, String requestId,
                                   ActionResultType resultType, String serverId,
                                   String serverDisplayName, String reason){
        sendResponse(source, Subchannel.ACTION_RESULT,
                new ActionResultResponse(requestId, resultType, serverId,
                        serverDisplayName, reason));
    }

    private void sendResponse (ServerConnection source, Subchannel subchannel, Object payload){
        byte[] data = MessageCodec.encode(subchannel, payload);
        source.sendPluginMessage(plugin.channelId(), data);
    }
    // 新增私有方法：

    /**
     * 校验消息来源是否为合法大厅服。
     */
    private boolean isFromLobby(ServerConnection connection) {
        String serverName = connection.getServerInfo().getName();
        return plugin.config().lobbyServers().contains(serverName);
    }

    /**
     * 校验玩家当前是否在 source 对应的服务器上。
     */
    private boolean isPlayerOnSource(UUID playerUuid, ServerConnection source) {
        Optional<Player> optPlayer = plugin.proxy().getPlayer(playerUuid);
        if (optPlayer.isEmpty()) return false;

        return optPlayer.get().getCurrentServer()
                .map(conn -> conn.getServerInfo().getName()
                        .equals(source.getServerInfo().getName()))
                .orElse(false);
    }
}