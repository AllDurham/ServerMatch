package com.servermatch.paper.cooldown;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 玩家级请求锁，防止同一玩家同时发起多个匹配/加入操作。
 * 线程安全。
 * <p>
 * <b>清理策略（双保险）：</b>
 * <ol>
 *   <li>收到 Velocity 响应后通过 {@link #unlock(UUID)} 解锁</li>
 *   <li>请求超时后由 {@link com.servermatch.paper.request.PendingRequestService} 回调解锁</li>
 *   <li>PlayerQuitEvent 中调用 {@link #unlock(UUID)} 兜底清理</li>
 * </ol>
 * 不能仅依赖 ACTION_RESULT 响应解锁——成功转服后玩家已离开大厅，
 * 响应不保证送达。
 */
public class PendingActionService {

    private final ConcurrentHashMap<UUID, String> pending = new ConcurrentHashMap<>();

    /**
     * 尝试锁定玩家。
     *
     * @param player    玩家 UUID
     * @param requestId 当前请求 ID
     * @return true 表示锁定成功，false 表示已有进行中的操作
     */
    public boolean tryLock(UUID player, String requestId) {
        return pending.putIfAbsent(player, requestId) == null;
    }

    /**
     * 解锁玩家。
     */
    public void unlock(UUID player) {
        pending.remove(player);
    }

    /**
     * 仅当 requestId 匹配时才解锁，防止新请求被旧回调误解锁。
     *
     * @return true 表示成功解锁
     */
    public boolean unlockIfMatch(UUID player, String requestId) {
        return pending.remove(player, requestId);
    }

    /**
     * 检查玩家是否有进行中的操作。
     */
    public boolean isLocked(UUID player) {
        return pending.containsKey(player);
    }
}