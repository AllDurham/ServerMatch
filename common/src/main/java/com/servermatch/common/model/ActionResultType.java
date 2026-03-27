package com.servermatch.common.model;

/**
 * 匹配/加入操作的业务结果类型。
 * Paper 端根据此枚举 switch 决定玩家提示文本。
 * 与 Velocity 内部连接状态无直接耦合——映射由 Velocity 端 ConnectionResultMapper 完成。
 */
public enum ActionResultType {
    SUCCESS,
    NO_ROOM,
    ALREADY_ON_SERVER,
    ALREADY_IN_PROGRESS,
    CONNECTION_CANCELLED,
    SERVER_DISCONNECTED,
    TIMEOUT,
    INTERNAL_ERROR,
    GROUP_NOT_FOUND,
    SERVER_NOT_FOUND,
    NOT_JOINABLE
}