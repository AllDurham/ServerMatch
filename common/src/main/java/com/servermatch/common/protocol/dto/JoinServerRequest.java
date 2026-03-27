package com.servermatch.common.protocol.dto;

import java.util.UUID;

/**
 * Paper→Velocity: 请求加入指定房间。
 *
 * @param requestId  请求唯一标识
 * @param playerUuid 发起请求的玩家 UUID
 * @param serverId   目标服务器 ID
 */
public record JoinServerRequest(
        String requestId,
        UUID playerUuid,
        String serverId
) {
}