package com.servermatch.paper.gui;

import com.servermatch.common.protocol.Subchannel;
import com.servermatch.common.protocol.dto.GroupStateResponse;
import com.servermatch.common.protocol.dto.QueryGroupRequest;
import com.servermatch.common.protocol.dto.ServerDetail;
import com.servermatch.paper.ServerMatchPaper;
import com.servermatch.paper.config.PaperConfig;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 构建并打开房间列表 GUI。
 * 所有 Inventory 操作在 Bukkit 主线程执行。
 * <p>
 * MVP 约束：单个分组房间数不超过 45（6行 GUI 减去底部功能栏）。
 * 不实现分页。超出部分不显示并输出控制台警告。
 */
public class RoomGui {

    private final ServerMatchPaper plugin;

    public RoomGui(ServerMatchPaper plugin) {
        this.plugin = plugin;
    }

    /**
     * 异步请求分组数据，然后在主线程打开 GUI。
     */
    public void open(Player player, String groupId) {
        String requestId = UUID.randomUUID().toString();
        UUID playerId = player.getUniqueId();

        QueryGroupRequest payload = new QueryGroupRequest(requestId, groupId);

        CompletableFuture<GroupStateResponse> future = plugin.messageBridge().sendRequest(
                Subchannel.QUERY_GROUP, payload, player,
                requestId, Subchannel.GROUP_STATE, playerId,
                plugin.paperConfig().requestTimeoutMs()
        );

        future.whenComplete((response, ex) -> {
            // 切回主线程构建 GUI
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;

                if (ex != null) {
                    player.sendMessage(plugin.paperConfig().prefixed("timeout"));
                    return;
                }

                buildAndShow(player, response);
            });
        });
    }

    private void buildAndShow(Player player, GroupStateResponse response) {
        PaperConfig config = plugin.paperConfig();
        PaperConfig.GuiConfig gui = config.gui();

        String title = gui.title().replace("%group_display%", response.groupDisplayName());
        int size = gui.rows() * 9;

        RoomGuiHolder holder = new RoomGuiHolder(response.groupId(), response);
        Inventory inv = Bukkit.createInventory(holder, size, title);
        holder.setInventory(inv);

        int maxRoomSlots = (gui.rows() - 1) * 9; // 最后一行留给功能按钮
        List<ServerDetail> servers = response.servers();

        if (servers.size() > maxRoomSlots) {
            plugin.getLogger().warning("Group '" + response.groupId()
                    + "' has " + servers.size() + " servers, exceeding GUI capacity "
                    + maxRoomSlots + ". Extra servers will not be shown.");
        }

        int displayCount = Math.min(servers.size(), maxRoomSlots);

        // 填充房间物品
        for (int i = 0; i < displayCount; i++) {
            ServerDetail server = servers.get(i);
            inv.setItem(i, createRoomItem(server, gui));
        }

        // 填充最后一行
        int lastRowStart = (gui.rows() - 1) * 9;
        if (gui.fillerEnabled()) {
            ItemStack fillerItem = createSimpleItem(
                    gui.filler().material(), gui.filler().name(), gui.filler().lore());
            for (int slot = lastRowStart; slot < size; slot++) {
                inv.setItem(slot, fillerItem);
            }
        }

        // 快速匹配按钮
        if (gui.quickMatchEnabled() && gui.quickMatchSlot() >= 0 && gui.quickMatchSlot() < size) {
            inv.setItem(gui.quickMatchSlot(), createSimpleItem(
                    gui.quickMatchButton().material(),
                    gui.quickMatchButton().name(),
                    gui.quickMatchButton().lore()));
        }

        player.openInventory(inv);
    }

    private ItemStack createRoomItem(ServerDetail server, PaperConfig.GuiConfig gui) {
        String category;
        if (!server.joinable() && server.status().name().equals("OFFLINE")) {
            category = "offline";
        } else if (!server.joinable() && server.status().name().equals("UNKNOWN")) {
            category = "unknown";
        } else if (server.joinable()) {
            category = "joinable";
        } else {
            category = "not-joinable";
        }

        PaperConfig.ItemTemplate template = gui.roomItems().getOrDefault(category,
                gui.roomItems().get("unknown"));
        if (template == null) {
            template = new PaperConfig.ItemTemplate(Material.BARRIER, "§c???", List.of());
        }

        String maxDisplay = server.maxPlayers() >= 0
                ? String.valueOf(server.maxPlayers()) : "?";

        String name = template.name()
                .replace("%server_display%", server.displayName())
                .replace("%server_name%", server.id());

        List<String> lore = new ArrayList<>();
        for (String line : template.lore()) {
            lore.add(line
                    .replace("%server_display%", server.displayName())
                    .replace("%server_name%", server.id())
                    .replace("%status_display%", server.statusDisplay())
                    .replace("%online%", String.valueOf(server.onlinePlayers()))
                    .replace("%max%", maxDisplay)
                    .replace("%max_display%", maxDisplay)
            );
        }

        // stale 提示
        if (server.stale()) {
            lore.add("");
            lore.add("§8⚠ 数据可能过期");
        }

        return createSimpleItem(template.material(), name, lore);
    }

    private ItemStack createSimpleItem(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    // ======================== InventoryHolder ========================

    /**
     * 自定义 InventoryHolder，携带 groupId 和响应数据。
     * 用于 RoomGuiListener 中识别点击事件来源。
     */
    public static class RoomGuiHolder implements InventoryHolder {

        private final String groupId;
        private final GroupStateResponse response;
        private Inventory inventory;

        public RoomGuiHolder(String groupId, GroupStateResponse response) {
            this.groupId = groupId;
            this.response = response;
        }

        void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        public String groupId() {
            return groupId;
        }

        public GroupStateResponse response() {
            return response;
        }
    }
}