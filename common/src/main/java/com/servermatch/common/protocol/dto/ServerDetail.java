package com.servermatch.common.protocol.dto;

import com.servermatch.common.model.RoomStatus;

/**
 * GroupStateResponse 中单个房间的完整展示数据，用于 GUI 渲染。
 *
 * @param id             服务器 ID
 * @param displayName    显示名
 * @param status         房间状态
 * @param statusDisplay  状态显示文本（来自 status-meta 配置）
 * @param joinable       是否可加入（来自 status-meta 配置）
 * @param onlinePlayers  在线人数
 * @param maxPlayers     最大人数，-1 表示未知
 * @param stale          数据是否陈旧（超过 stale-threshold-ms 未更新）
 * @param lastUpdatedAt  上次成功更新的 epoch millis，0 表示从未成功更新
 */
public record ServerDetail(
        String id,
        String displayName,
        RoomStatus status,
        String statusDisplay,
        boolean joinable,
        int onlinePlayers,
        int maxPlayers,
        boolean stale,
        long lastUpdatedAt
) {
}