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
}
