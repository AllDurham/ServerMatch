package com.servermatch.paper.cooldown;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 管理玩家操作冷却，防止高频操作。
 * 线程安全，可在任意线程调用。
 */
public class CooldownService {

    private final ConcurrentHashMap<UUID, Map<String, Long>> cooldowns = new ConcurrentHashMap<>();

    /** 冷却类别常量 */
    public static final String CATEGORY_ACTION = "action";
    public static final String CATEGORY_GUI = "gui";

    /**
     * 尝试获取操作许可。
     *
     * @param player     玩家 UUID
     * @param category   冷却类别
     * @param cooldownMs 冷却时长（毫秒）
     * @return true 表示允许操作（冷却已过或首次），false 表示仍在冷却中
     */
    public boolean tryAcquire(UUID player, String category, long cooldownMs) {
        long now = System.currentTimeMillis();
        Map<String, Long> playerCooldowns = cooldowns.computeIfAbsent(
                player, k -> new ConcurrentHashMap<>());

        Long lastTime = playerCooldowns.get(category);
        if (lastTime != null && (now - lastTime) < cooldownMs) {
            return false;
        }
        playerCooldowns.put(category, now);
        return true;
    }

    /**
     * 获取剩余冷却时间（毫秒）。
     *
     * @return 剩余毫秒，0 表示无冷却
     */
    public long getRemainingMs(UUID player, String category, long cooldownMs) {
        Map<String, Long> playerCooldowns = cooldowns.get(player);
        if (playerCooldowns == null) return 0;

        Long lastTime = playerCooldowns.get(category);
        if (lastTime == null) return 0;

        long elapsed = System.currentTimeMillis() - lastTime;
        return Math.max(0, cooldownMs - elapsed);
    }

    /**
     * 清理玩家的所有冷却记录。在 PlayerQuitEvent 中调用。
     */
    public void clear(UUID player) {
        cooldowns.remove(player);
    }
}