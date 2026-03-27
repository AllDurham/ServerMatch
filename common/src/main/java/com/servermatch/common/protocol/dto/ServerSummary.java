package com.servermatch.common.protocol.dto;

import com.servermatch.common.model.RoomStatus;

/**
 * StateSyncPayload 中单个房间的极简快照。
 * 仅用于 PlaceholderAPI，不用于 GUI 渲染。
 *
 * @param id            服务器 ID
 * @param status        房间状态
 * @param statusDisplay 状态显示文本（来自 status-meta）
 * @param onlinePlayers 在线人数
 * @param joinable      是否可加入（来自 status-meta 配置）
 */
public record ServerSummary(
        String id,
        RoomStatus status,
        String statusDisplay,
        int onlinePlayers,
        boolean joinable
) {
}