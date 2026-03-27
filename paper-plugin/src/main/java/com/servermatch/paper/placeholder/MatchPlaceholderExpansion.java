package com.servermatch.paper.placeholder;

import com.servermatch.common.protocol.dto.GroupSummary;
import com.servermatch.common.protocol.dto.ServerSummary;
import com.servermatch.paper.ServerMatchPaper;
import com.servermatch.paper.cache.LocalStateCache;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * PlaceholderAPI 扩展。
 * <p>
 * 支持的占位符：
 * <ul>
 *   <li>%match_group_online_&lt;group&gt;% — 分组总在线人数</li>
 *   <li>%match_group_joinable_&lt;group&gt;% — 分组可加入房间数</li>
 *   <li>%match_group_servers_&lt;group&gt;% — 分组总房间数</li>
 *   <li>%match_group_display_&lt;group&gt;% — 分组显示名</li>
 *   <li>%match_server_status_&lt;server&gt;% — 指定房间状态显示名</li>
 *   <li>%match_server_online_&lt;server&gt;% — 指定房间在线人数</li>
 *   <li>%match_server_joinable_&lt;server&gt;% — 指定房间是否可加入（true/false）</li>
 * </ul>
 * <p>
 * 所有数据来自 {@link LocalStateCache}，由 Velocity StateSync 定时推送更新。
 */
public class MatchPlaceholderExpansion extends PlaceholderExpansion {

    private final ServerMatchPaper plugin;
    private final LocalStateCache cache;
    private static final String DEFAULT_VALUE = "N/A";

    public MatchPlaceholderExpansion(ServerMatchPaper plugin) {
        this.plugin = plugin;
        this.cache = plugin.localStateCache();
    }

    @Override
    public @NotNull String getIdentifier() {
        return "match";
    }

    @Override
    public @NotNull String getAuthor() {
        return "ServerMatch";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(OfflinePlayer player, @NotNull String params) {
        // 格式: group_online_<groupId> / server_status_<serverId> / ...
        // 至少需要 3 个部分: category_field_id

        int firstUnderscore = params.indexOf('_');
        if (firstUnderscore < 0) return DEFAULT_VALUE;

        String category = params.substring(0, firstUnderscore);
        String remaining = params.substring(firstUnderscore + 1);

        int secondUnderscore = remaining.indexOf('_');
        if (secondUnderscore < 0) return DEFAULT_VALUE;

        String field = remaining.substring(0, secondUnderscore);
        String id = remaining.substring(secondUnderscore + 1);

        if (id.isEmpty()) return DEFAULT_VALUE;

        return switch (category) {
            case "group" -> handleGroup(field, id);
            case "server" -> handleServer(field, id);
            default -> DEFAULT_VALUE;
        };
    }

    private String handleGroup(String field, String groupId) {
        GroupSummary summary = cache.getGroupSummary(groupId);
        if (summary == null) return DEFAULT_VALUE;

        return switch (field) {
            case "online" -> String.valueOf(summary.totalOnline());
            case "joinable" -> String.valueOf(summary.joinableCount());
            case "servers" -> String.valueOf(summary.totalServers());
            case "display" -> summary.displayName();
            default -> DEFAULT_VALUE;
        };
    }

    private String handleServer(String field, String serverId) {
        ServerSummary summary = cache.getServerSummary(serverId);
        if (summary == null) return DEFAULT_VALUE;

        return switch (field) {
            case "status" -> summary.statusDisplay();
            case "online" -> String.valueOf(summary.onlinePlayers());
            case "joinable" -> String.valueOf(summary.joinable());
            default -> DEFAULT_VALUE;
        };
    }
}