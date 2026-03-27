package com.servermatch.velocity.config;

/**
 * 分组中单个服务器的配置条目。
 *
 * @param id          Velocity 中注册的服务器名，必须与 velocity.toml 中一致
 * @param displayName 显示名，用于 GUI 和 PlaceholderAPI
 */
public record ServerEntry(
        String id,
        String displayName
) {
}