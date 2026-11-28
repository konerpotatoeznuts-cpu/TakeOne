package dev.takeone;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import org.bukkit.entity.Player;

/**
 * Strips the "glowing" bit from crew members' metadata before it reaches a protagonist,
 * so the protagonist's screen (the one being recorded) never shows the outline.
 * Only loaded when PacketEvents is installed.
 */
final class GlowHider extends PacketListenerAbstract {

    private static final byte GLOWING_BIT = 0x40;
    private final TakeOne plugin;

    GlowHider(TakeOne plugin) {
        super(PacketListenerPriority.NORMAL);
        this.plugin = plugin;
    }

    void register() {
        PacketEvents.getAPI().getEventManager().registerListener(this);
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() != PacketType.Play.Server.ENTITY_METADATA) return;
        Object who = event.getPlayer();
        if (!(who instanceof Player viewer)) return;
        if (!plugin.data().isProtagonist(viewer.getUniqueId())) return;

        WrapperPlayServerEntityMetadata packet = new WrapperPlayServerEntityMetadata(event);
        if (!plugin.display().isCrewGlowing(packet.getEntityId())) return;

        boolean changed = false;
        for (Object o : packet.getEntityMetadata()) {
            EntityData data = (EntityData) o;
            if (data.getIndex() == 0 && data.getValue() instanceof Byte flags && (flags & GLOWING_BIT) != 0) {
                data.setValue((byte) (flags & ~GLOWING_BIT));
                changed = true;
            }
        }
        if (changed) event.markForReEncode(true);
    }
}
