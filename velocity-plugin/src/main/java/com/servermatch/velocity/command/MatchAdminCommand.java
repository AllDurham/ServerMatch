package com.servermatch.velocity.command;

import com.servermatch.common.model.ServerState;
import com.servermatch.common.model.StatusMeta;
import com.servermatch.velocity.ServerMatchVelocity;
import com.servermatch.velocity.config.GroupDefinition;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 管理员命令 /matchadmin
 * <p>
 * 子命令：
 * - reload  重载配置
 * - status  查看全部分组和房间状态
 * - debug   切换调试模式
 */
public class MatchAdminCommand implements SimpleCommand {

    private final ServerMatchVelocity plugin;

    public MatchAdminCommand(ServerMatchVelocity plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(Invocation invocation) {
        CommandSource source = invocation.source();
        String[] args = invocation.arguments();

        if (args.length == 0) {
            sendUsage(source);
            return;
        }

        switch (args[0].toLowerCase()) {
            case "reload" -> handleReload(source);
            case "status" -> handleStatus(source);
            case "debug" -> handleDebug(source);
            default -> sendUsage(source);
        }
    }

    @Override
    public boolean hasPermission(Invocation invocation) {
        return invocation.source().hasPermission("servermatch.admin");
    }

    @Override
    public CompletableFuture<List<String>> suggestAsync(Invocation invocation) {
        if (invocation.arguments().length <= 1) {
            return CompletableFuture.completedFuture(
                    List.of("reload", "status", "debug"));
        }
        return CompletableFuture.completedFuture(List.of());
    }

    private void handleReload(CommandSource source) {
        boolean success = plugin.reload();
        if (success) {
            source.sendMessage(Component.text("ServerMatch 配置重载成功", NamedTextColor.GREEN));
        } else {
            source.sendMessage(Component.text("ServerMatch 重载失败，请查看控制台", NamedTextColor.RED));
        }
    }

    private void handleStatus(CommandSource source) {
        if (!plugin.isEnabled()) {
            source.sendMessage(Component.text("ServerMatch 未启用", NamedTextColor.RED));
            return;
        }

        source.sendMessage(Component.text("=== ServerMatch 状态 ===", NamedTextColor.AQUA));

        for (GroupDefinition group : plugin.groupManager().getAllGroups()) {
            source.sendMessage(Component.text(
                    "  [" + group.groupId() + "] " + group.displayName()
                            + " (策略: " + group.strategy() + ")",
                    NamedTextColor.YELLOW));

            List<ServerState> states = plugin.stateCache().getStates(group.groupId());
            for (ServerState state : states) {
                StatusMeta meta = plugin.groupManager().getStatusMeta(state.status());
                String line = String.format(
                        "    %s (%s) — %s | 玩家: %d/%s | failCount: %d | online: %s",
                        state.id(), state.displayName(),
                        meta.displayName(),
                        state.onlinePlayers(),
                        state.maxPlayers() >= 0 ? String.valueOf(state.maxPlayers()) : "?",
                        state.failCount(),
                        state.online()
                );

                NamedTextColor color = state.online()
                        ? (meta.joinable() ? NamedTextColor.GREEN : NamedTextColor.RED)
                        : NamedTextColor.GRAY;

                source.sendMessage(Component.text(line, color));
            }
        }
    }

    private void handleDebug(CommandSource source) {
        // debug 是 MatchConfig record 的不可变字段
        // 简易方案：用 volatile 标志覆盖配置的 debug 值
        // 完整方案需要 reload，这里给出提示
        source.sendMessage(Component.text(
                "当前 debug=" + plugin.config().debug() + "，修改请编辑 config.yml 后 /matchadmin reload",
                NamedTextColor.YELLOW));
    }

    private void sendUsage(CommandSource source) {
        source.sendMessage(Component.text("用法: /matchadmin <reload|status|debug>", NamedTextColor.GRAY));
    }
}