package dev.takeone;

import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/** Detects Bedrock (Geyser/Floodgate) players without a compile-time dependency. */
final class Bedrock {

    private Object floodgate;
    private Method floodgateCheck;
    private Object geyser;
    private Method geyserCheck;

    Bedrock(Logger log) {
        try {
            Class<?> c = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            floodgate = c.getMethod("getInstance").invoke(null);
            floodgateCheck = c.getMethod("isFloodgatePlayer", UUID.class);
            log.info("Floodgate found: Bedrock players will get nametag + particle team indicators.");
            return;
        } catch (Throwable ignored) { }
        try {
            Class<?> c = Class.forName("org.geysermc.geyser.api.GeyserApi");
            geyser = c.getMethod("api").invoke(null);
            geyserCheck = c.getMethod("isBedrockPlayer", UUID.class);
            log.info("Geyser found: Bedrock players will get nametag + particle team indicators.");
        } catch (Throwable ignored) {
            log.info("Neither Floodgate nor Geyser API found; guessing Bedrock players by UUID.");
        }
    }

    boolean isBedrock(Player p) {
        UUID id = p.getUniqueId();
        try {
            if (floodgateCheck != null) return (boolean) floodgateCheck.invoke(floodgate, id);
            if (geyserCheck != null) return (boolean) geyserCheck.invoke(geyser, id);
        } catch (Throwable ignored) { }
        // Floodgate UUIDs look like 00000000-0000-0000-xxxx-xxxxxxxxxxxx
        return id.getMostSignificantBits() == 0L;
    }
}
