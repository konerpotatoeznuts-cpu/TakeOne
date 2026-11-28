package dev.takeone;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSystemChatMessage;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * Keeps vanilla command confirmations ("Set own game mode to Creative", "Teleported ...") and other
 * ops' "[Alex: ...]" broadcasts off the protagonist's chat. Errors (red) always get through, and so do
 * normal chat, join/leave and death messages. Only loaded when PacketEvents is installed.
 */
final class QuietCommands extends PacketListenerAbstract {

    private final TakeOne plugin;

    QuietCommands(TakeOne plugin) {
        super(PacketListenerPriority.NORMAL);
        this.plugin = plugin;
    }

    void register() {
        PacketEvents.getAPI().getEventManager().registerListener(this);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() != PacketType.Play.Server.SYSTEM_CHAT_MESSAGE) return;
        Object who = event.getPlayer();
        if (!(who instanceof Player viewer)) return;
        if (!plugin.quietFor(viewer)) return;

        WrapperPlayServerSystemChatMessage packet = new WrapperPlayServerSystemChatMessage(event);
        if (packet.isOverlay()) return; // action bar, not chat
        String json;
        try {
            json = packet.getMessageJson();
        } catch (Throwable t) {
            return;
        }
        if (json == null) return;

        boolean adminBroadcast = json.contains("\"chat.type.admin\"");
        boolean vanillaCommand = json.contains("\"translate\":\"commands.");
        if (!adminBroadcast && !vanillaCommand) return;          // chat, joins, deaths, plugins: untouched
        if (isError(json)) return;                                 // errors always show
        if (adminBroadcast && !plugin.getConfig().getBoolean("protagonist.hide-admin-broadcasts", true)) return;
        if (!adminBroadcast && alwaysShow(json)) return;           // answers like /list, /seed

        event.setCancelled(true);
        if (!adminBroadcast) TakeOne.sync(() -> { if (viewer.isOnline()) plugin.successPing(viewer); });
    }

    private static boolean isError(String json) {
        return json.contains("\"color\":\"red\"") || json.contains("\"color\":\"dark_red\"")
                || json.contains("\\u00a7c") || json.contains("§c") || json.contains("§4");
    }

    private boolean alwaysShow(String json) {
        List<String> keys = plugin.getConfig().getStringList("protagonist.always-show");
        for (String k : keys) if (json.contains("\"translate\":\"" + k)) return true;
        return false;
    }
}
