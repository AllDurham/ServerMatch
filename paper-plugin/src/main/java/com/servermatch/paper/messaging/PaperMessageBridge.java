package com.servermatch.paper.messaging;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.servermatch.common.protocol.MessageCodec;
import com.servermatch.common.protocol.ProtocolConstants;
import com.servermatch.common.protocol.Subchannel;
import com.servermatch.common.protocol.dto.StateSyncPayload;
import com.servermatch.paper.ServerMatchPaper;
import com.servermatch.paper.cache.LocalStateCache;
import com.servermatch.paper.request.PendingRequestService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 封装 Plugin Messaging 的注册、发送、接收。
 * <p>
 * <b>线程约束：</b>
 * <ul>
 *   <li>{@link #send} 必须在 Bukkit 主线程调用</li>
 *   <li>{@link #onPluginMessageReceived} 由 Bukkit 在主线程回调</li>
 * </ul>
 * <p>
 * <b>发送失败处理：</b>若发送时玩家已下线或通道不可用，
 * 方法会及时完成 future 异常并释放 pending 锁，不会静默丢失。
 */
public class PaperMessageBridge implements PluginMessageListener {

    private final ServerMatchPaper plugin;
    private final Logger logger;
    private final PendingRequestService pendingRequests;
    private final LocalStateCache localStateCache;

    public PaperMessageBridge(ServerMatchPaper plugin,
                              PendingRequestService pendingRequests,
                              LocalStateCache localStateCache) {
        this.plugin = plugin;
        this.logger = plugin.getLogger();
        this.pendingRequests = pendingRequests;
        this.localStateCache = localStateCache;
    }

    /**
     * 注册 Plugin Messaging 通道。在 onEnable 中调用。
     */
    public void register() {
        Bukkit.getMessenger().registerOutgoingPluginChannel(plugin, ProtocolConstants.CHANNEL);
        Bukkit.getMessenger().registerIncomingPluginChannel(plugin, ProtocolConstants.CHANNEL, this);
        logger.info("Plugin messaging channel registered: " + ProtocolConstants.CHANNEL);
    }

    /**
     * 注销通道。在 onDisable 中调用。
     */
    public void unregister() {
        Bukkit.getMessenger().unregisterOutgoingPluginChannel(plugin, ProtocolConstants.CHANNEL);
        Bukkit.getMessenger().unregisterIncomingPluginChannel(plugin, ProtocolConstants.CHANNEL, this);
    }

    /**
     * 发送请求并注册 pending。必须在主线程调用。
     *
     * @param subchannel  消息类型
     * @param payload     数据对象
     * @param carrier     作为 Plugin Messaging 载体的在线玩家
     * @param requestId   请求 ID
     * @param expected    期望的响应 subchannel
     * @param playerId    发起请求的玩家 UUID
     * @param timeoutMs   超时毫秒
     * @param <T>         期望的响应类型
     * @return 异步结果 future
     */
    public <T> CompletableFuture<T> sendRequest(
            Subchannel subchannel,
            Object payload,
            Player carrier,
            String requestId,
            Subchannel expected,
            UUID playerId,
            long timeoutMs
    ) {
        // 先注册 pending，再发送——确保响应不会在注册前到达
        CompletableFuture<T> future = pendingRequests.register(
                requestId, expected, playerId, timeoutMs);

        if (!trySend(subchannel, payload, carrier)) {
            // 发送失败：取消 future，释放 pending
            future.completeExceptionally(
                    new IOException("Failed to send plugin message: player offline or channel unavailable"));
            return future;
        }

        return future;
    }

    /**
     * 发送无需响应的消息（目前未使用，预留）。必须在主线程调用。
     */
    public boolean sendFireAndForget(Subchannel subchannel, Object payload, Player carrier) {
        return trySend(subchannel, payload, carrier);
    }

    /**
     * 尝试发送消息。
     *
     * @return true 发送成功，false 玩家已离线或通道不可用
     */
    private boolean trySend(Subchannel subchannel, Object payload, Player carrier) {
        if (carrier == null || !carrier.isOnline()) {
            logger.warning("Cannot send plugin message: carrier player is null or offline");
            return false;
        }

        try {
            byte[] data = MessageCodec.encode(subchannel, payload);
            carrier.sendPluginMessage(plugin, ProtocolConstants.CHANNEL, data);

            if (plugin.isDebug()) {
                logger.info("[MSG OUT] subchannel=" + subchannel
                        + ", carrier=" + carrier.getName()
                        + ", bytes=" + data.length);
            }
            return true;
        } catch (Exception e) {
            logger.log(Level.WARNING, "Failed to send plugin message", e);
            return false;
        }
    }

    // ======================== 接收回调 ========================

    @Override
    public void onPluginMessageReceived(
            @NotNull String channel,
            @NotNull Player player,
            byte @NotNull [] data
    ) {
        if (!channel.equals(ProtocolConstants.CHANNEL)) return;

        MessageCodec.DecodedMessage decoded;
        try {
            decoded = MessageCodec.decode(data);
        } catch (IOException e) {
            logger.warning("Failed to decode incoming plugin message: " + e.getMessage());
            return;
        }

        if (plugin.isDebug()) {
            logger.info("[MSG IN] subchannel=" + decoded.subchannel());
        }

        switch (decoded.subchannel()) {
            case STATE_SYNC -> handleStateSync(decoded);
            case GROUP_STATE, ACTION_RESULT -> handleResponse(decoded);
            default -> logger.warning("Unexpected incoming subchannel: " + decoded.subchannel());
        }
    }

    private void handleStateSync(MessageCodec.DecodedMessage decoded) {
        try {
            StateSyncPayload payload = decoded.parsePayload(StateSyncPayload.class);
            localStateCache.update(payload);
        } catch (Exception e) {
            logger.log(Level.WARNING, "Failed to parse StateSync payload", e);
        }
    }

    private void handleResponse(MessageCodec.DecodedMessage decoded) {
        // 从 JSON 中提取 requestId（轻量解析，避免完整反序列化两次）
        String requestId = extractRequestId(decoded.json());
        if (requestId == null) {
            logger.warning("Response missing requestId, subchannel=" + decoded.subchannel());
            return;
        }

        pendingRequests.complete(requestId, decoded.subchannel(), decoded.json());
    }

    /**
     * 轻量提取 JSON 中的 requestId 字段值。
     * 避免完整反序列化（完整反序列化在 PendingRequestService.complete 中做）。
     */
    private String extractRequestId(String json) {
        try {
            JsonObject obj = JsonParser.parseString(json).getAsJsonObject();
            if (obj.has("requestId")) {
                return obj.get("requestId").getAsString();
            }
        } catch (Exception e) {
            logger.warning("Failed to extract requestId from JSON: " + e.getMessage());
        }
        return null;
    }
}