package com.servermatch.common.protocol.dto;

import java.util.Map;

/**
 * Velocity 定时推送给大厅服的轻量摘要数据。
 * 专用于 PlaceholderAPI，不用于 GUI 渲染。
 *
 * @param groups  分组 ID → 分组聚合统计
 * @param servers 服务器 ID → 极简快照
 */
public record StateSyncPayload(
        Map<String, GroupSummary> groups,
        Map<String, ServerSummary> servers
) {
}