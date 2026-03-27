package com.servermatch.paper.request;

import com.servermatch.common.protocol.Subchannel;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 管理单个异步请求的回调、超时、玩家关联。
 *
 * @param requestId            请求唯一标识
 * @param expectedSubchannel   期望的响应消息类型
 * @param playerId             发起请求的玩家 UUID，用于退出时清理
 * @param future               异步结果 future（JSON 字符串）
 * @param expireAt             过期时间戳（epoch millis）
 * @param <T>                  响应类型（实际存储为 String JSON，由调用方反序列化）
 */
public record PendingRequest<T>(
        String requestId,
        Subchannel expectedSubchannel,
        UUID playerId,
        CompletableFuture<T> future,
        long expireAt
) {
}