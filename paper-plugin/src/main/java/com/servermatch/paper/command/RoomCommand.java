package com.servermatch.paper.command;

import com.servermatch.common.model.ActionResultType;
import com.servermatch.common.protocol.Subchannel;
import com.servermatch.common.protocol.dto.ActionResultResponse;
import com.servermatch.common.protocol.dto.JoinServerRequest;
import com.servermatch.common.protocol.dto.QuickMatchRequest;
import com.servermatch.paper.ServerMatchPaper;
import com.servermatch.paper.config.PaperConfig;
import com.servermatch.paper.cooldown.CooldownService;
import com.servermatch.paper.cooldown.PendingActionService;
import com.servermatch.paper.gui.RoomGui;
import com.servermatch.paper.messaging.PaperMessageBridge;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * /room 命令主入口。
 * <p>
 * 子命令：
 * <ul>
 *   <li>/room list &lt;group&gt; — 打开房间 GUI</li>
 *   <li>/room match &lt;group&gt; — 快速匹配</li>
 *   <li>/room join &lt;server&gt; — 加入指定房间</li>
 *   <li>/room reload — 重载配置（需要 servermatch.admin）</li>
 * </ul>
 */
public class RoomCommand implements CommandExecutor, TabCompleter {

    private final ServerMatchPaper plugin;

    public RoomCommand(ServerMatchPaper plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§c该命令只能由玩家执行");
            return true;
        }

        if (args.length == 0) {
            sendUsage(player);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "list" -> handleList(player, args);
            case "match" -> handleMatch(player, args);
            case "join" -> handleJoin(player, args);
            case "reload" -> handleReload(player);
            default -> sendUsage(player);
        }
        return true;
    }

    // ======================== list ========================

    private void handleList(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(config().prefixed("group-not-found").replace("%group%", "?"));
            return;
        }
        String groupId = args[1];

        CooldownService cd = plugin.cooldownService();
        if (!cd.tryAcquire(player.getUniqueId(), CooldownService.CATEGORY_GUI, config().guiCooldownMs())) {
            player.sendMessage(config().prefixed("cooldown"));
            return;
        }

        player.sendMessage(config().prefixed("gui-opening"));

        RoomGui roomGui = new RoomGui(plugin);
        roomGui.open(player, groupId);
    }

    // ======================== match ========================

    private void handleMatch(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(config().prefixed("group-not-found").replace("%group%", "?"));
            return;
        }
        String groupId = args[1];
        UUID playerId = player.getUniqueId();

        if (!checkCooldownAndLock(player, playerId)) return;

        String requestId = UUID.randomUUID().toString();
        PendingActionService pas = plugin.pendingActionService();

        if (!pas.tryLock(playerId, requestId)) {
            player.sendMessage(config().prefixed("pending"));
            return;
        }

        player.sendMessage(config().prefixed("matching"));

        PaperMessageBridge bridge = plugin.messageBridge();
        QuickMatchRequest payload = new QuickMatchRequest(requestId, playerId, groupId);

        CompletableFuture<ActionResultResponse> future = bridge.sendRequest(
                Subchannel.QUICK_MATCH, payload, player,
                requestId, Subchannel.ACTION_RESULT, playerId,
                config().requestTimeoutMs()
        );

        future.whenComplete((result, ex) -> {
            // 一定解锁，无论成功/失败/超时/发送失败
            pas.unlockIfMatch(playerId, requestId);

            // 切回主线程处理结果
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;

                if (ex != null) {
                    player.sendMessage(config().prefixed("timeout"));
                    return;
                }

                handleActionResult(player, result);
            });
        });
    }

    // ======================== join ========================

    private void handleJoin(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage("§c用法: /room join <服务器名>");
            return;
        }
        String serverId = args[1];
        UUID playerId = player.getUniqueId();

        if (!checkCooldownAndLock(player, playerId)) return;

        String requestId = UUID.randomUUID().toString();
        PendingActionService pas = plugin.pendingActionService();

        if (!pas.tryLock(playerId, requestId)) {
            player.sendMessage(config().prefixed("pending"));
            return;
        }

        PaperMessageBridge bridge = plugin.messageBridge();
        JoinServerRequest payload = new JoinServerRequest(requestId, playerId, serverId);

        CompletableFuture<ActionResultResponse> future = bridge.sendRequest(
                Subchannel.JOIN_SERVER, payload, player,
                requestId, Subchannel.ACTION_RESULT, playerId,
                config().requestTimeoutMs()
        );

        future.whenComplete((result, ex) -> {
            pas.unlockIfMatch(playerId, requestId);

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;

                if (ex != null) {
                    player.sendMessage(config().prefixed("timeout"));
                    return;
                }

                handleActionResult(player, result);
            });
        });
    }

    // ======================== reload ========================

    private void handleReload(Player player) {
        if (!player.hasPermission("servermatch.admin")) {
            player.sendMessage("§c你没有权限执行此操作");
            return;
        }
        boolean success = plugin.reload();
        player.sendMessage(success
                ? "§aServerMatch 配置重载成功"
                : "§cServerMatch 配置重载失败，请查看控制台");
    }

    // ======================== 公共逻辑 ========================

    private boolean checkCooldownAndLock(Player player, UUID playerId) {
        CooldownService cd = plugin.cooldownService();
        if (!cd.tryAcquire(playerId, CooldownService.CATEGORY_ACTION, config().actionCooldownMs())) {
            player.sendMessage(config().prefixed("cooldown"));
            return false;
        }
        return true;
    }

    private void handleActionResult(Player player, ActionResultResponse result) {
        PaperConfig cfg = config();

        if (result.resultType() == ActionResultType.SUCCESS) {
            String msg = cfg.prefixed("match-success")
                    .replace("%server%", result.serverDisplayName() != null
                            ? result.serverDisplayName() : result.serverId());
            player.sendMessage(msg);

            // 附带 reason 警告（如 stale 数据提示）
            if (result.reason() != null && !result.reason().isEmpty()) {
                player.sendMessage("§e" + result.reason());
            }
        } else {
            String typeMsg = cfg.resultMessage(result.resultType());
            player.sendMessage(cfg.prefix() + typeMsg);

            if (result.reason() != null && !result.reason().isEmpty()) {
                player.sendMessage("§7" + result.reason());
            }
        }
    }

    private void sendUsage(Player player) {
        player.sendMessage("§e用法:");
        player.sendMessage("§7  /room list <分组> §8— 查看房间列表");
        player.sendMessage("§7  /room match <分组> §8— 快速匹配");
        player.sendMessage("§7  /room join <服务器> §8— 加入指定房间");
    }

    private PaperConfig config() {
        return plugin.paperConfig();
    }

    // ======================== Tab 补全 ========================

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                @NotNull String label, @NotNull String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(List.of("list", "match", "join"));
            if (sender.hasPermission("servermatch.admin")) subs.add("reload");
            return filter(subs, args[0]);
        }

        if (args.length == 2) {
            return switch (args[0].toLowerCase()) {
                case "list", "match" -> filter(
                        new ArrayList<>(plugin.localStateCache().getGroupIds()), args[1]);
                case "join" -> filter(
                        new ArrayList<>(plugin.localStateCache().getServerIds()), args[1]);
                default -> List.of();
            };
        }

        return List.of();
    }

    private List<String> filter(List<String> options, String input) {
        String lower = input.toLowerCase();
        return options.stream()
                .filter(s -> s.toLowerCase().startsWith(lower))
                .toList();
    }
}