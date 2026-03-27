package com.servermatch.common.protocol.dto;

import java.util.List;

/**
 * Velocity→Paper: 返回单个分组全部房间详情（GUI 用）。
 *
 * @param requestId        对应请求的 ID
 * @param groupId          分组 ID
 * @param groupDisplayName 分组显示名
 * @param servers          该组全部房间详情列表
 */
public record GroupStateResponse(
        String requestId,
        String groupId,
        String groupDisplayName,
        List<ServerDetail> servers
) {
}