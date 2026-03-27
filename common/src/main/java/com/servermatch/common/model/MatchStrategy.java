package com.servermatch.common.model;

/**
 * 快速匹配排序策略。每个分组独立配置。
 */
public enum MatchStrategy {
    /** 优先进入人数最多的可加入房间 */
    MOST_PLAYERS,
    /** 优先进入人数最少的可加入房间 */
    LEAST_PLAYERS
}