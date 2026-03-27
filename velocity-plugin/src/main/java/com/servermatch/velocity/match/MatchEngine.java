package com.servermatch.velocity.match;

import com.servermatch.common.model.MatchStrategy;
import com.servermatch.common.model.RoomStatus;
import com.servermatch.common.model.ServerState;
import com.servermatch.common.model.StatusMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 快速匹配核心算法。无状态纯函数，可在任意线程调用。
 */
public class MatchEngine {

    /**
     * 从候选房间中选出最佳可加入房间。
     *
     * @param states           某分组下所有房间的当前状态
     * @param strategy         匹配策略
     * @param statusMeta       状态元数据（决定 joinable）
     * @param staleThresholdMs 数据陈旧阈值（毫秒）
     * @return 最佳房间，或 empty 表示无可用房间
     */
    public Optional<ServerState> match(
            List<ServerState> states,
            MatchStrategy strategy,
            Map<RoomStatus, StatusMeta> statusMeta,
            long staleThresholdMs
    ) {
        long now = System.currentTimeMillis();

        // 1. 过滤可加入房间
        List<ServerState> candidates = new ArrayList<>();
        for (ServerState state : states) {
            if (!state.online()) continue;

            StatusMeta meta = statusMeta.getOrDefault(state.status(), StatusMeta.DEFAULT);
            if (!meta.joinable()) continue;

            if (isStale(state, now, staleThresholdMs)) continue;

            candidates.add(state);
        }

        if (candidates.isEmpty()) {
            return Optional.empty();
        }

        // 2. 排序
        Comparator<ServerState> comparator = switch (strategy) {
            case MOST_PLAYERS -> Comparator.comparingInt(ServerState::onlinePlayers).reversed();
            case LEAST_PLAYERS -> Comparator.comparingInt(ServerState::onlinePlayers);
        };
        candidates.sort(comparator);

        // 3. 同分随机打散：找出排名第一档的所有候选
        int bestScore = candidates.getFirst().onlinePlayers();
        List<ServerState> topTier = new ArrayList<>();
        for (ServerState c : candidates) {
            boolean sameScore = switch (strategy) {
                case MOST_PLAYERS -> c.onlinePlayers() == bestScore;
                case LEAST_PLAYERS -> c.onlinePlayers() == bestScore;
            };
            if (sameScore) {
                topTier.add(c);
            } else {
                break; // 已排序，后续不可能相等
            }
        }

        // 4. 从同分候选中随机选一个
        Collections.shuffle(topTier);
        return Optional.of(topTier.getFirst());
    }

    private boolean isStale(ServerState state, long now, long thresholdMs) {
        if (state.lastUpdatedAt() == 0L) {
            // 从未成功更新过，视为陈旧
            return true;
        }
        return (now - state.lastUpdatedAt()) > thresholdMs;
    }
}