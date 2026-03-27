package com.servermatch.common.protocol;

/**
 * Plugin Messaging 消息类型标识。
 * 编码时写入 name()，解码时用 valueOf() 还原。
 */
public enum Subchannel {
    /** Paper→Velocity: 请求某分组全部房间详情 */
    QUERY_GROUP,
    /** Velocity→Paper: 返回分组房间详情（GUI 用） */
    GROUP_STATE,
    /** Paper→Velocity: 请求快速匹配 */
    QUICK_MATCH,
    /** Paper→Velocity: 请求加入指定房间 */
    JOIN_SERVER,
    /** Velocity→Paper: 匹配/加入操作结果 */
    ACTION_RESULT,
    /** Velocity→Paper: 定时摘要推送（PlaceholderAPI 用） */
    STATE_SYNC
}