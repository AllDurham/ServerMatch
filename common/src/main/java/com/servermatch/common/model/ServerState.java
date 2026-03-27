package com.servermatch.common.model;

/**
 * Velocity 端维护的单个房间完整状态快照。
 * 仅在 Velocity 进程内存中使用，不直接序列化传给 Paper。
 * 向 Paper 传输时转换为 ServerDetail（GUI 详情）或 ServerSummary（摘要）。
 *
 * @param id             Velocity 注册的服务器名，如 "BedWars1V1-Mushroom"
 * @param displayName    配置的中文显示名，如 "蘑菇岛"
 * @param groupId        所属分组 ID，如 "bw-solo"
 * @param status         解析后的房间状态
 * @param onlinePlayers  当前在线人数
 * @param maxPlayers     最大人数，-1 表示未知（弱依赖，不参与匹配过滤）
 * @param online         服务器是否在线（failCount < offlineThreshold）
 * @param rawMotd        原始 MOTD 文本（含颜色码），仅用于调试
 * @param strippedMotd   剥离颜色码后的 MOTD 文本，用于状态匹配
 * @param failCount      连续 ping 失败次数
 * @param lastUpdatedAt  上次成功更新的时间戳（epoch millis），0 表示从未成功更新
 */
public record ServerState(
        String id,
        String displayName,
        String groupId,
        RoomStatus status,
        int onlinePlayers,
        int maxPlayers,
        boolean online,
        String rawMotd,
        String strippedMotd,
        int failCount,
        long lastUpdatedAt
) {
    /**
     * 构造一个初始的离线状态。
     * lastUpdatedAt 设为 0 表示"从未成功更新过"，与真正的成功 ping 时间区分。
     */
    public static ServerState initialOffline(String id, String displayName, String groupId) {
        return new ServerState(
                id, displayName, groupId,
                RoomStatus.OFFLINE,
                0, -1, false,
                "", "",
                0, 0L
        );
    }
}