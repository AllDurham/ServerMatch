package com.servermatch.velocity.group;

import com.servermatch.common.model.RoomStatus;
import com.servermatch.common.model.StatusMeta;
import com.servermatch.velocity.config.GroupDefinition;
import com.servermatch.velocity.config.MatchConfig;
import com.servermatch.velocity.config.ServerEntry;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 管理分组定义，提供分组→服务器列表查询和状态元数据访问。
 * 初始化时加载，运行时只读。reload 时整体替换实例。
 */
public class ServerGroupManager {

    private final Map<String, GroupDefinition> groups;
    private final Map<RoomStatus, StatusMeta> statusMeta;
    /** serverId → groupId 反向索引 */
    private final Map<String, String> serverToGroup;
    /** serverId → ServerEntry 反向索引 */
    private final Map<String, ServerEntry> serverEntries;

    public ServerGroupManager(MatchConfig config) {
        this.groups = config.groups();
        this.statusMeta = config.statusMeta();

        Map<String, String> s2g = new HashMap<>();
        Map<String, ServerEntry> entries = new HashMap<>();
        for (GroupDefinition group : groups.values()) {
            for (ServerEntry entry : group.servers()) {
                s2g.put(entry.id(), group.groupId());
                entries.put(entry.id(), entry);
            }
        }
        this.serverToGroup = Collections.unmodifiableMap(s2g);
        this.serverEntries = Collections.unmodifiableMap(entries);
    }

    public GroupDefinition getGroup(String groupId) {
        return groups.get(groupId);
    }

    public Collection<GroupDefinition> getAllGroups() {
        return groups.values();
    }

    public boolean groupExists(String groupId) {
        return groups.containsKey(groupId);
    }

    public List<ServerEntry> getServers(String groupId) {
        GroupDefinition g = groups.get(groupId);
        return g != null ? g.servers() : List.of();
    }

    /**
     * 通过 serverId 查找所属分组 ID。
     *
     * @return 分组 ID，不存在时返回 null
     */
    public String getGroupIdForServer(String serverId) {
        return serverToGroup.get(serverId);
    }

    /**
     * 通过 serverId 查找配置的 ServerEntry。
     *
     * @return ServerEntry，不存在时返回 null
     */
    public ServerEntry getServerEntry(String serverId) {
        return serverEntries.get(serverId);
    }

    /** 获取所有被管理的 serverId 集合 */
    public Collection<String> getAllServerIds() {
        return serverToGroup.keySet();
    }

    /**
     * 查询指定状态是否可加入。
     */
    public boolean isJoinable(RoomStatus status) {
        StatusMeta meta = statusMeta.get(status);
        return meta != null && meta.joinable();
    }

    /**
     * 获取指定状态的 StatusMeta。不存在时返回 DEFAULT。
     */
    public StatusMeta getStatusMeta(RoomStatus status) {
        return statusMeta.getOrDefault(status, StatusMeta.DEFAULT);
    }
}