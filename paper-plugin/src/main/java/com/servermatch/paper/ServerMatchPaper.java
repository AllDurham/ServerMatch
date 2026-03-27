package com.servermatch.paper;

import com.servermatch.paper.cache.LocalStateCache;
import com.servermatch.paper.command.RoomCommand;
import com.servermatch.paper.config.PaperConfig;
import com.servermatch.paper.cooldown.CooldownService;
import com.servermatch.paper.cooldown.PendingActionService;
import com.servermatch.paper.gui.RoomGuiListener;
import com.servermatch.paper.listener.PlayerListener;
import com.servermatch.paper.messaging.PaperMessageBridge;
import com.servermatch.paper.placeholder.MatchPlaceholderExpansion;
import com.servermatch.paper.request.PendingRequestService;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * ServerMatch Paper 大厅端插件主类。
 * 仅安装在大厅/枢纽服务器。
 */
public class ServerMatchPaper extends JavaPlugin {

    private PaperConfig paperConfig;
    private CooldownService cooldownService;
    private PendingActionService pendingActionService;
    private PendingRequestService pendingRequestService;
    private LocalStateCache localStateCache;
    private PaperMessageBridge messageBridge;

    @Override
    public void onEnable() {
        // 1. 加载配置
        try {
            this.paperConfig = PaperConfig.load(this);
        } catch (Exception e) {
            getLogger().severe("Failed to load config.yml: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // 2. 初始化服务
        this.cooldownService = new CooldownService();
        this.pendingActionService = new PendingActionService();
        this.pendingRequestService = new PendingRequestService(this);
        this.localStateCache = new LocalStateCache();

        // 3. 初始化消息桥
        this.messageBridge = new PaperMessageBridge(this, pendingRequestService, localStateCache);
        messageBridge.register();

        // 4. 注册事件监听
        getServer().getPluginManager().registerEvents(
                new PlayerListener(cooldownService, pendingActionService, pendingRequestService),
                this
        );

        // 5. 注册事件监听（GUI）
        getServer().getPluginManager().registerEvents(
                new RoomGuiListener(this), this
        );

        // 6. 注册命令
        var roomCmd = getCommand("room");
        if (roomCmd != null) {
            RoomCommand roomCommand = new RoomCommand(this);
            roomCmd.setExecutor(roomCommand);
            roomCmd.setTabCompleter(roomCommand);
        }

        // 7. 注册 PlaceholderAPI
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new MatchPlaceholderExpansion(this).register();
            getLogger().info("PlaceholderAPI expansion registered");
        }

        getLogger().info("ServerMatch Paper enabled (lobby mode)");
    }

    @Override
    public void onDisable() {
        if (messageBridge != null) {
            messageBridge.unregister();
        }
        if (pendingRequestService != null) {
            // 取消所有未完成的异步请求
            for (var player : getServer().getOnlinePlayers()) {
                pendingRequestService.cancelForPlayer(player.getUniqueId());
                if (pendingActionService != null) {
                    pendingActionService.unlock(player.getUniqueId());
                }
                if (cooldownService != null) {
                    cooldownService.clear(player.getUniqueId());
                }
            }
        }
        getLogger().info("ServerMatch Paper disabled");
    }

    /**
     * 重载配置。
     *
     * @return true 重载成功
     */
    public boolean reload() {
        try {
            this.paperConfig = PaperConfig.load(this);
            getLogger().info("Config reloaded successfully");
            return true;
        } catch (Exception e) {
            getLogger().severe("Failed to reload config: " + e.getMessage());
            return false;
        }
    }

    // ======================== 服务访问器 ========================

    public PaperConfig paperConfig() {
        return paperConfig;
    }

    public CooldownService cooldownService() {
        return cooldownService;
    }

    public PendingActionService pendingActionService() {
        return pendingActionService;
    }

    public PendingRequestService pendingRequestService() {
        return pendingRequestService;
    }

    public LocalStateCache localStateCache() {
        return localStateCache;
    }

    public PaperMessageBridge messageBridge() {
        return messageBridge;
    }
    public boolean isDebug() {
        return paperConfig != null && paperConfig.debug();
    }
}