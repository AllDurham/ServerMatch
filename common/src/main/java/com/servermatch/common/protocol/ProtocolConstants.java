package com.servermatch.common.protocol;

/**
 * Plugin Messaging 通道常量。
 */
public final class ProtocolConstants {

    private ProtocolConstants() {
    }

    /**
     * 完整通道标识符。
     * Paper 端用此字符串注册 incoming/outgoing channel。
     */
    public static final String CHANNEL = "servermatch:main";

    /**
     * 通道命名空间。
     * Velocity 端用 MinecraftChannelIdentifier.from(CHANNEL_NAMESPACE, CHANNEL_NAME) 构造标识。
     */
    public static final String CHANNEL_NAMESPACE = "servermatch";

    /** 通道名称 */
    public static final String CHANNEL_NAME = "main";
}