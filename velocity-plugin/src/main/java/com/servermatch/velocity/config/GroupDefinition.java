package com.servermatch.velocity.config;

import com.servermatch.common.model.MatchStrategy;

import java.util.List;

/**
 * 单个服务器分组的完整配置定义。
 *
 * @param groupId     分组 ID，如 "bw-solo"
 * @param displayName 显示名，如 "起床战争 单挑"
 * @param strategy    快速匹配排序策略
 * @param servers     该组包含的服务器列表
 */
public record GroupDefinition(
        String groupId,
        String displayName,
        MatchStrategy strategy,
        List<ServerEntry> servers
) {
}