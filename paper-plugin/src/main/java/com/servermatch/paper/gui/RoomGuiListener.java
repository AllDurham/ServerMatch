package com.servermatch.paper.gui;

import com.servermatch.common.model.ActionResultType;
import com.servermatch.common.protocol.Subchannel;
import com.servermatch.common.protocol.dto.ActionResultResponse;
import com.servermatch.common.protocol.dto.GroupStateResponse;
import com.servermatch.common.protocol.dto.JoinServerRequest;
import com.servermatch.common.protocol.dto.QuickMatchRequest;
import com.servermatch.common.protocol.dto.ServerDetail;
import com.servermatch.paper.ServerMatchPaper;
import com.servermatch.paper.config.PaperConfig;
import com.servermatch.paper.cooldown.CooldownService;
import com.servermatch.paper.cooldown.PendingActionService;
import com.servermatch.paper.messaging.PaperMessageBridge;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 处理房间 GUI 的点击事件。
 * 所有处理都在 Bukkit 主线程。
 */
public class RoomGuiListener implements Listener {

    private final ServerMatchPaper plugin;

    public RoomGuiListener(ServerMatchPaper plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof RoomGui.RoomGuiHolder holder)) return;

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null) return;
        // 忽略点击玩家背包
        if (event.getClickedInventory() != event.getInventory()) return;

        int slot = event.getRawSlot();
        PaperConfig config = plugin.paperConfig();
        PaperConfig.GuiConfig gui = config.gui();

        // 检查是否点击了快速匹配按钮
        if (gui.quickMatchEnabled() && slot == gui.quickMatchSlot()) {
            handleQuickMatch(player, holder.groupId());
            return;
        }

        // 检查是否点击了房间物品
        GroupStateResponse response = holder.response();
        int maxRoomSlots = (gui.rows() - 1) * 9;
        if (slot < 0 || slot >= maxRoomSlots) return;

        List<ServerDetail> servers = response.servers();
        if (slot >= servers.size()) return;

        ServerDetail server = servers.get(slot);

        if (!server.joinable()) {
            player.sendMessage(config.prefixed("join-not-joinable")
                    .replace("%status%", server.statusDisplay()));
            return;
        }

        handleJoinServer(player, server.id());
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof RoomGui.RoomGuiHolder) {
            event.setCancelled(true);
        }
    }

    // ======================== 快速匹配 ========================

    private void handleQuickMatch(Player player, String groupId) {
        UUID playerId = player.getUniqueId();
        PaperConfig config = plugin.paperConfig();

        if (!checkCooldownAndLock(player, playerId)) return;

        String requestId = UUID.randomUUID().toString();
        PendingActionService pas = plugin.pendingActionService();

        if (!pas.tryLock(playerId, requestId)) {
            player.sendMessage(config.prefixed("pending"));
            return;
        }

        player.closeInventory();
        player.sendMessage(config.prefixed("matching"));

        PaperMessageBridge bridge = plugin.messageBridge();
        QuickMatchRequest payload = new QuickMatchRequest(requestId, playerId, groupId);

        CompletableFuture<ActionResultResponse> future = bridge.sendRequest(
                Subchannel.QUICK_MATCH, payload, player,
                requestId, Subchannel.ACTION_RESULT, playerId,
                config.requestTimeoutMs()
        );

        future.whenComplete((result, ex) -> {
            pas.unlockIfMatch(playerId, requestId);

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (ex != null) {
                    player.sendMessage(config.prefixed("timeout"));
                    return;
                }
                showActionResult(player, result);
            });
        });
    }

    // ======================== 加入指定房间 ========================

    private void handleJoinServer(Player player, String serverId) {
        UUID playerId = player.getUniqueId();
        PaperConfig config = plugin.paperConfig();

        if (!checkCooldownAndLock(player, playerId)) return;

        String requestId = UUID.randomUUID().toString();
        PendingActionService pas = plugin.pendingActionService();

        if (!pas.tryLock(playerId, requestId)) {
            player.sendMessage(config.prefixed("pending"));
            return;
        }

        player.closeInventory();

        PaperMessageBridge bridge = plugin.messageBridge();
        JoinServerRequest payload = new JoinServerRequest(requestId, playerId, serverId);

        CompletableFuture<ActionResultResponse> future = bridge.sendRequest(
                Subchannel.JOIN_SERVER, payload, player,
                requestId, Subchannel.ACTION_RESULT, playerId,
                config.requestTimeoutMs()
        );

        future.whenComplete((result, ex) -> {
            pas.unlockIfMatch(playerId, requestId);

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (ex != null) {
                    player.sendMessage(config.prefixed("timeout"));
                    return;
                }
                showActionResult(player, result);
            });
        });
    }

    // ======================== 公共逻辑 ========================

    private boolean checkCooldownAndLock(Player player, UUID playerId) {
        CooldownService cd = plugin.cooldownService();
        if (!cd.tryAcquire(playerId, CooldownService.CATEGORY_ACTION, plugin.paperConfig().actionCooldownMs())) {
            player.sendMessage(plugin.paperConfig().prefixed("cooldown"));
            return false;
        }
        return true;
    }

    private void showActionResult(Player player, ActionResultResponse result) {
        PaperConfig cfg = plugin.paperConfig();

        if (result.resultType() == ActionResultType.SUCCESS) {
            String serverName = result.serverDisplayName() != null
                    ? result.serverDisplayName() : result.serverId();
            player.sendMessage(cfg.prefixed("match-success")
                    .replace("%server%", serverName != null ? serverName : "unknown"));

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
}