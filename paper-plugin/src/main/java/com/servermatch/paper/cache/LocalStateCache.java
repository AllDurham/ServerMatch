package com.servermatch.paper.cache;

import com.servermatch.common.protocol.dto.GroupSummary;
import com.servermatch.common.protocol.dto.ServerSummary;
import com.servermatch.common.protocol.dto.StateSyncPayload;

import java.util.Collections;
import java.util.Map;

/**
 * Paper 端本地状态缓存。
 * 存储来自 Velocity StateSync 推送的摘要数据，供 PlaceholderAPI 零延迟读取。
 * <p>
 * 写入在消息接收回调中（主线程），读取可能在主线程或异步线程（PlaceholderAPI）。
 * 使用 volatile 引用替换保证可见性。
 */
public class LocalStateCache {

    private volatile Map<String, GroupSummary> groupSummaries = Collections.emptyMap();
    private volatile Map<String, ServerSummary> serverSummaries = Collections.emptyMap();

    /**
     * 接收 StateSync 推送时整体替换缓存。
     */
    public void update(StateSyncPayload payload) {
        this.groupSummaries = payload.groups() != null
                ? Map.copyOf(payload.groups()) : Collections.emptyMap();
        this.serverSummaries = payload.servers() != null
                ? Map.copyOf(payload.servers()) : Collections.emptyMap();
    }

    public GroupSummary getGroupSummary(String groupId) {
        return groupSummaries.get(groupId);
    }

    public ServerSummary getServerSummary(String serverId) {
        return serverSummaries.get(serverId);
    }

    public int getGroupOnline(String groupId) {
        GroupSummary s = groupSummaries.get(groupId);
        return s != null ? s.totalOnline() : 0;
    }

    public int getGroupJoinable(String groupId) {
        GroupSummary s = groupSummaries.get(groupId);
        return s != null ? s.joinableCount() : 0;
    }

    public int getGroupTotal(String groupId) {
        GroupSummary s = groupSummaries.get(groupId);
        return s != null ? s.totalServers() : 0;
    }

    /**
     * 获取所有分组 ID 集合（用于 Placeholder tab 补全等）。
     */
    public java.util.Set<String> getGroupIds() {
        return groupSummaries.keySet();
    }

    /**
     * 获取所有服务器 ID 集合。
     */
    public java.util.Set<String> getServerIds() {
        return serverSummaries.keySet();
    }
}