package com.servermatch.paper.request;

import com.servermatch.common.protocol.MessageCodec;
import com.servermatch.common.protocol.Subchannel;
import com.servermatch.common.protocol.dto.ActionResultResponse;
import com.servermatch.common.protocol.dto.GroupStateResponse;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 管理所有待响应的异步请求。
 * <p>
 * 提供注册、完成、超时、按玩家清理能力。
 * 超时后自动移除并触发 onTimeout 回调。
 */
public class PendingRequestService {

    private final ConcurrentHashMap<String, PendingRequest<?>> pending = new ConcurrentHashMap<>();
    private final Logger logger;

    public PendingRequestService(JavaPlugin plugin) {
        this.logger = plugin.getLogger();
    }


    /**
     * 注册一个待响应请求。
     *
     * @param requestId  请求 ID
     * @param expected   期望的响应 subchannel
     * @param playerId   发起请求的玩家
     * @param timeoutMs  超时毫秒
     * @param <T>        响应类型
     * @return 异步结果 future
     */
    @SuppressWarnings("unchecked")
    public <T> CompletableFuture<T> register(
            String requestId, Subchannel expected, UUID playerId, long timeoutMs) {

        CompletableFuture<T> future = new CompletableFuture<>();
        long expireAt = System.currentTimeMillis() + timeoutMs;

        PendingRequest<T> request = new PendingRequest<>(
                requestId, expected, playerId, future, expireAt);
        PendingRequest<?> existing = pending.putIfAbsent(requestId, request);
        if (existing != null) {
            throw new IllegalStateException("Duplicate requestId: " + requestId);
        }

        future.orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .whenComplete((result, ex) -> {
                    pending.remove(requestId);
                    if (ex instanceof TimeoutException) {
                        logger.warning("Request " + requestId + " timed out for player " + playerId);
                    }
                });


        return future;
    }

    /**
     * 收到响应时调用，完成对应的 future。
     *
     * @param requestId        请求 ID
     * @param actualSubchannel 实际收到的 subchannel
     * @param json             JSON payload
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void complete(String requestId, Subchannel actualSubchannel, String json) {
        PendingRequest<?> request = pending.remove(requestId);
        if (request == null) {
            // 已超时或重复响应，忽略
            return;
        }

        if (request.expectedSubchannel() != actualSubchannel) {
            logger.log(Level.WARNING,
                    "Subchannel mismatch for request {0}: expected {1}, got {2}",
                    new Object[]{requestId, request.expectedSubchannel(), actualSubchannel});
            ((CompletableFuture) request.future()).completeExceptionally(
                    new IllegalStateException("Subchannel mismatch: expected "
                            + request.expectedSubchannel() + ", got " + actualSubchannel));
            return;
        }

        Object decoded = switch (actualSubchannel) {
            case GROUP_STATE -> MessageCodec.fromJson(json, GroupStateResponse.class);
            case ACTION_RESULT -> MessageCodec.fromJson(json, ActionResultResponse.class);
            default -> {
                logger.warning("Unexpected response subchannel: " + actualSubchannel);
                ((CompletableFuture) request.future()).completeExceptionally(
                        new IllegalStateException("Unexpected subchannel: " + actualSubchannel));
                yield null;
            }
        };

        if (decoded != null) {
            ((CompletableFuture) request.future()).complete(decoded);
        }
    }

    /**
     * 取消指定玩家的所有待响应请求。
     * 在 PlayerQuitEvent 中调用。
     */
    public void cancelForPlayer(UUID playerId) {
        var iterator = pending.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            PendingRequest<?> request = entry.getValue();
            if (request.playerId().equals(playerId)) {
                // 仅当 value 未被并发替换时才移除
                if (pending.remove(entry.getKey(), request)) {
                    request.future().cancel(false);
                }
            }
        }
    }
}