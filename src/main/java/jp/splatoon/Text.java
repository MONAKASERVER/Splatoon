package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.command.CommandSender;

/** Small helpers for building chat components. */
public final class Text {

    private Text() {
    }

    public static final Component PREFIX =
            Component.text("[スプラ] ", NamedTextColor.AQUA, TextDecoration.BOLD);

    public static Component info(String message) {
        return PREFIX.append(Component.text(message, NamedTextColor.WHITE));
    }

    public static Component error(String message) {
        return PREFIX.append(Component.text(message, NamedTextColor.RED));
    }

    public static Component success(String message) {
        return PREFIX.append(Component.text(message, NamedTextColor.GREEN));
    }

    public static Component plain(String message) {
        return Component.text(message, NamedTextColor.WHITE);
    }

    public static void send(CommandSender sender, String message) {
        sender.sendMessage(info(message));
    }

    public static void sendError(CommandSender sender, String message) {
        sender.sendMessage(error(message));
    }

    /** Formats seconds as m:ss. */
    public static String time(int seconds) {
        int safe = Math.max(0, seconds);
        return (safe / 60) + ":" + String.format("%02d", safe % 60);
    }

    /** Formats a percentage with one decimal. */
    public static String percent(double value) {
        return String.format(java.util.Locale.ROOT, "%.1f%%", value);
    }
}
