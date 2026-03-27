package com.servermatch.velocity;

import com.servermatch.velocity.command.MatchAdminCommand;
import com.google.inject.Inject;
import com.servermatch.common.protocol.ProtocolConstants;
import com.servermatch.velocity.config.MatchConfig;
import com.servermatch.velocity.group.ServerGroupManager;
import com.servermatch.velocity.match.MatchEngine;
import com.servermatch.velocity.messaging.IncomingMessageHandler;
import com.servermatch.velocity.messaging.StateSyncService;
import com.servermatch.velocity.ping.MotdStatusParser;
import com.servermatch.velocity.ping.ServerPinger;
import com.servermatch.velocity.state.ServerStateCache;
import com.servermatch.velocity.transfer.TransferExecutor;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import org.slf4j.Logger;

import java.nio.file.Path;

@Plugin(
        id = "servermatch",
        name = "ServerMatch",
        version = "1.0.0-SNAPSHOT",
        authors = {"ServerMatch"},
        description = "Cross-server room matching for Minecraft networks"
)
public class ServerMatchVelocity {

    private final ProxyServer proxy;
    private final Logger logger;
    private final Path dataDirectory;

    private MatchConfig config;
    private ServerGroupManager groupManager;
    private ServerStateCache stateCache;
    private MotdStatusParser motdParser;
    private MatchEngine matchEngine;
    private TransferExecutor transferExecutor;
    private ServerPinger pinger;
    private StateSyncService syncService;
    private MinecraftChannelIdentifier channelId;
    private boolean enabled;

    @Inject
    public ServerMatchVelocity(ProxyServer proxy, Logger logger,
                               @DataDirectory Path dataDirectory) {
        this.proxy = proxy;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
    }

    @Subscribe
    public void onProxyInitialization(ProxyInitializeEvent event) {
        if (!loadAndInit()) {
            logger.error("ServerMatch failed to initialize — plugin is inactive");
            return;
        }
        this.enabled = true;

        int totalServers = config.groups().values().stream()
                .mapToInt(g -> g.servers().size())
                .sum();
        logger.info("ServerMatch enabled — {} groups, {} servers",
                config.groups().size(), totalServers);
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        shutdown();
        logger.info("ServerMatch disabled");
    }

    /**
     * 热重载配置与服务。由管理员命令调用。
     *
     * @return true 重载成功
     */
    public boolean reload() {
        shutdown();
        if (!loadAndInit()) {
            logger.error("Reload failed — plugin is now inactive");
            this.enabled = false;
            return false;
        }
        this.enabled = true;
        logger.info("ServerMatch reloaded successfully");
        return true;
    }

    // ======================== 生命周期内部方法 ========================

    private boolean loadAndInit() {
        // 1. 加载配置
        try {
            this.config = MatchConfig.load(dataDirectory, logger);
        } catch (Exception e) {
            logger.error("Failed to load config.yml", e);
            return false;
        }

        if (config.groups().isEmpty()) {
            logger.error("Config validation failed: no groups defined");
            return false;
        }
        if (config.statusRules().isEmpty()) {
            logger.error("Config validation failed: no status-rules defined");
            return false;
        }

        // 2. 构建服务
        this.groupManager = new ServerGroupManager(config);
        this.stateCache = new ServerStateCache(groupManager);
        this.motdParser = new MotdStatusParser(config.statusRules());
        this.matchEngine = new MatchEngine();
        this.transferExecutor = new TransferExecutor(logger);

        // 3. 注册 Plugin Messaging 通道（重复注册无副作用）
        this.channelId = MinecraftChannelIdentifier.from(ProtocolConstants.CHANNEL);
        proxy.getChannelRegistrar().register(channelId);

        // 4. 注册消息监听
        IncomingMessageHandler messageHandler = new IncomingMessageHandler(this);
        proxy.getEventManager().register(this, messageHandler);

        // 5. 启动后台任务
        this.pinger = new ServerPinger(this);
        pinger.start();

        this.syncService = new StateSyncService(this);
        syncService.start();

// 在 syncService.start() 之后增加：
        var commandMeta = proxy.getCommandManager()
                .metaBuilder("matchadmin")
                .aliases("ma")
                .plugin(this)
                .build();
        proxy.getCommandManager().register(commandMeta, new MatchAdminCommand(this));
        return true;
    }

    private void shutdown() {
        if (pinger != null) {
            pinger.stop();
            pinger = null;
        }
        if (syncService != null) {
            syncService.stop();
            syncService = null;
        }
        // 注销本插件注册的所有事件监听器（含 IncomingMessageHandler）
        proxy.getEventManager().unregisterListeners(this);
        if (channelId != null) {
            proxy.getChannelRegistrar().unregister(channelId);
            channelId = null;
        }
    }

    // ======================== 服务访问器 ========================

    public ProxyServer proxy() { return proxy; }

    public Logger logger() { return logger; }

    public MatchConfig config() { return config; }

    public ServerGroupManager groupManager() { return groupManager; }

    public ServerStateCache stateCache() { return stateCache; }

    public MotdStatusParser motdParser() { return motdParser; }

    public MatchEngine matchEngine() { return matchEngine; }

    public TransferExecutor transferExecutor() { return transferExecutor; }

    public MinecraftChannelIdentifier channelId() { return channelId; }

    public boolean isEnabled() { return enabled; }
}