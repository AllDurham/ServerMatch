package com.servermatch.common.model;

/**
 * 房间状态标签。纯标识枚举，不携带任何业务属性。
 * joinable / displayName 等语义由配置中的 StatusMeta 决定。
 */
public enum RoomStatus {
    WAITING,
    STARTING,
    RUNNING,
    ENDING,
    FULL,
    RESTARTING,
    OFFLINE,
    UNKNOWN
}