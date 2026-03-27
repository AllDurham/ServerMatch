package com.servermatch.velocity.config;

import com.servermatch.common.model.RoomStatus;

/**
 * 单条 MOTD → RoomStatus 匹配规则，从配置文件 status-rules 节解析。
 *
 * @param targetStatus 匹配成功后赋予的房间状态
 * @param matchMode    匹配模式
 * @param pattern      匹配文本或正则表达式
 * @param ignoreCase   是否忽略大小写（默认 true）
 */
public record StatusRule(
        RoomStatus targetStatus,
        MatchMode matchMode,
        String pattern,
        boolean ignoreCase
) {

    /**
     * MOTD 文本匹配模式。
     */
    public enum MatchMode {
        CONTAINS,
        EXACT,
        REGEX
    }
}