package com.servermatch.paper.listener;

import com.servermatch.paper.cooldown.CooldownService;
import com.servermatch.paper.cooldown.PendingActionService;
import com.servermatch.paper.request.PendingRequestService;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.UUID;

/**
 * 监听玩家退出事件，清理所有关联的运行时状态。
 * <p>
 * 这是 pending 清理的"双保险"之一：
 * <ol>
 *   <li>正常路径：收到 Velocity 响应 → 解锁</li>
 *   <li>超时路径：CompletableFuture 超时 → 解锁</li>
 *   <li>退出兜底：PlayerQuitEvent → 强制清理一切</li>
 * </ol>
 * 成功转服后玩家离开大厅服会触发此事件，
 * 此时 ACTION_RESULT 不保证已送达，因此必须在此兜底清理。
 */
public class PlayerListener implements Listener {

    private final CooldownService cooldownService;
    private final PendingActionService pendingActionService;
    private final PendingRequestService pendingRequestService;

    public PlayerListener(CooldownService cooldownService,
                          PendingActionService pendingActionService,
                          PendingRequestService pendingRequestService) {
        this.cooldownService = cooldownService;
        this.pendingActionService = pendingActionService;
        this.pendingRequestService = pendingRequestService;
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();

        // 1. 清理冷却记录
        cooldownService.clear(playerId);

        // 2. 释放请求锁
        pendingActionService.unlock(playerId);

        // 3. 取消所有待响应请求
        pendingRequestService.cancelForPlayer(playerId);
    }
}