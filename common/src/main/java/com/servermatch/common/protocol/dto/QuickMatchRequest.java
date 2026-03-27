package com.servermatch.common.protocol.dto;

import java.util.UUID;

/**
 * Paper→Velocity: 请求快速匹配。
 *
 * @param requestId  请求唯一标识
 * @param playerUuid 发起匹配的玩家 UUID
 * @param groupId    目标分组 ID
 */
public record QuickMatchRequest(
        String requestId,
        UUID playerUuid,
        String groupId
) {
}