package com.servermatch.common.model;

/**
 * 单个 RoomStatus 的运行时配置属性。
 * 由 Velocity 端从 status-meta 配置节解析构建。
 *
 * @param displayName 状态显示文本，如 "等待中"
 * @param joinable    该状态下的房间是否允许玩家加入
 */
public record StatusMeta(
        String displayName,
        boolean joinable
) {
    /** 当配置中缺少某个 RoomStatus 的 meta 时使用的兜底值 */
    public static final StatusMeta DEFAULT = new StatusMeta("未知", false);
}