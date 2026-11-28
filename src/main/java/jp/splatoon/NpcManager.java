package jp.splatoon;

import org.bukkit.entity.Player;

import java.util.List;

/**
 * Optional Citizens integration. Kept behind an interface so the plugin can
 * start normally when Citizens is not installed.
 */
public interface NpcManager {

    boolean available();

    void enable();

    void disable();

    boolean create(Player player, NpcAction action, String name);

    /** Removes the nearest managed NPC within the radius. Returns the removed count. */
    int removeNear(Player player, double radius);

    List<String> list();

    /** Returns the live/stored location of the first placed NPC with {@code action}, or null if none is placed. */
    default org.bukkit.Location locationOf(NpcAction action) {
        return null;
    }
}
