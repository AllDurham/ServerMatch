package com.servermatch.velocity.state;

import com.servermatch.common.model.RoomStatus;
import com.servermatch.common.model.ServerState;
import com.servermatch.velocity.config.ServerEntry;
import com.servermatch.velocity.group.ServerGroupManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 线程安全的房间状态缓存。
 * key = serverId，value = 最新的 ServerState 快照。
 * 初始化时为所有配置中的服务器创建 initialOffline 状态。
 */
public class ServerStateCache {

    private final ConcurrentHashMap<String, ServerState> cache;

    public ServerStateCache(ServerGroupManager groupManager) {
        this.cache = new ConcurrentHashMap<>();

        // 为所有配置的服务器初始化离线状态
        for (var group : groupManager.getAllGroups()) {
            for (ServerEntry entry : group.servers()) {
                cache.put(entry.id(), ServerState.initialOffline(
                        entry.id(), entry.displayName(), group.groupId()));
            }
        }
    }

    /**
     * 获取单个服务器的当前状态。
     *
     * @return ServerState，不存在时返回 null
     */
    public ServerState getState(String serverId) {
        return cache.get(serverId);
    }

    /**
     * 获取某分组下所有服务器的当前状态快照。
     */
    public List<ServerState> getStates(String groupId) {
        List<ServerState> result = new ArrayList<>();
        for (ServerState state : cache.values()) {
            if (groupId.equals(state.groupId())) {
                result.add(state);
            }
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * 原子递增 failCount，保留其他字段。
     * @return 更新后的 failCount，-1 表示未找到
     */
    public int incrementFailCount(String serverId) {
        ServerState updated = cache.computeIfPresent(serverId, (id, current) ->
                new ServerState(
                        current.id(), current.displayName(), current.groupId(),
                        current.status(), current.onlinePlayers(), current.maxPlayers(),
                        current.online(), current.rawMotd(), current.strippedMotd(),
                        current.failCount() + 1, current.lastUpdatedAt()
                )
        );
        return updated != null ? updated.failCount() : -1;
    }

    /**
     * 原子标记为离线。
     */
    public void markOffline(String serverId, int failCount) {
        cache.computeIfPresent(serverId, (id, current) ->
                new ServerState(
                        current.id(), current.displayName(), current.groupId(),
                        RoomStatus.OFFLINE, 0, -1,
                        false, current.rawMotd(), current.strippedMotd(),
                        failCount, current.lastUpdatedAt()
                )
        );
    }

    /**
     * 原子更新状态（仅当 serverId 已存在时才更新）。
     */
    public void updateState(ServerState newState) {
        cache.compute(newState.id(), (id, existing) -> newState);
    }

    /**
     * 返回全部缓存的不可变快照。
     */
    public Map<String, ServerState> snapshot() {
        return Collections.unmodifiableMap(new ConcurrentHashMap<>(cache));
    }
}