package com.servermatch.common.protocol.dto;

/**
 * StateSyncPayload 中单个分组的聚合统计。
 * 供 PlaceholderAPI 使用。
 *
 * @param groupId       分组 ID
 * @param displayName   分组显示名
 * @param totalOnline   该组所有房间的 onlinePlayers 之和
 * @param joinableCount 该组中状态可加入且在线的房间数
 * @param totalServers  该组配置的总房间数
 */
public record GroupSummary(
        String groupId,
        String displayName,
        int totalOnline,
        int joinableCount,
        int totalServers
) {
}