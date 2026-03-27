package com.servermatch.velocity.transfer;

import com.servermatch.common.model.ActionResultType;
import com.velocitypowered.api.proxy.ConnectionRequestBuilder;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import org.slf4j.Logger;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 执行玩家转服，处理完整连接结果。
 * 维护 transferring 集合防止同一玩家并发转服。
 *
 * <p>
 * <b>重要：</b>成功转服后玩家已离开原大厅服，此时通过 Plugin Messaging
 * 回传的 ACTION_RESULT 不保证能被旧大厅服可靠收到（玩家已不在该连接上）。
 * Paper 端必须通过 PlayerQuitEvent + 请求超时双保险机制清理 pending 状态，
 * 不能仅依赖收到 SUCCESS 响应来解锁。
 */
public class TransferExecutor {

    private final Logger logger;
    private final Set<UUID> transferring = ConcurrentHashMap.newKeySet();

    public TransferExecutor(Logger logger) {
        this.logger = logger;
    }

    /**
     * 执行转服。
     *
     * @param player 要转服的玩家
     * @param target 目标服务器
     * @return 业务结果类型的 future
     */
    public CompletableFuture<ActionResultType> transfer(Player player, RegisteredServer target) {
        UUID uuid = player.getUniqueId();

        if (!transferring.add(uuid)) {
            return CompletableFuture.completedFuture(ActionResultType.ALREADY_IN_PROGRESS);
        }

        return player.createConnectionRequest(target)
                .connect()
                .thenApply(result -> mapResult(result, player, target))
                .exceptionally(ex -> {
                    logger.warn("Transfer failed for {} → {}: {}",
                            player.getUsername(), target.getServerInfo().getName(),
                            ex.getMessage());
                    return ActionResultType.INTERNAL_ERROR;
                })
                .whenComplete((resultType, ex) -> transferring.remove(uuid));
    }

    /**
     * 检查玩家是否正在转服中。
     */
    public boolean isTransferring(UUID playerUuid) {
        return transferring.contains(playerUuid);
    }

    private ActionResultType mapResult(
            ConnectionRequestBuilder.Result result,
            Player player,
            RegisteredServer target
    ) {
        ConnectionRequestBuilder.Status status = result.getStatus();

        return switch (status) {
            case SUCCESS -> {
                logger.debug("Transfer success: {} → {}",
                        player.getUsername(), target.getServerInfo().getName());
                yield ActionResultType.SUCCESS;
            }
            case ALREADY_CONNECTED -> {
                logger.debug("Already connected: {} on {}",
                        player.getUsername(), target.getServerInfo().getName());
                yield ActionResultType.ALREADY_ON_SERVER;
            }
            case CONNECTION_IN_PROGRESS -> {
                logger.debug("Connection in progress for {}",
                        player.getUsername());
                yield ActionResultType.ALREADY_IN_PROGRESS;
            }
            case CONNECTION_CANCELLED -> {
                logger.debug("Connection cancelled for {} → {}",
                        player.getUsername(), target.getServerInfo().getName());
                yield ActionResultType.CONNECTION_CANCELLED;
            }
            case SERVER_DISCONNECTED -> {
                logger.warn("Server disconnected during transfer: {} → {}",
                        player.getUsername(), target.getServerInfo().getName());
                yield ActionResultType.SERVER_DISCONNECTED;
            }
        };
    }
}