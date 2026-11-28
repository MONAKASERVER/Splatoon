package jp.splatoon;

import org.bukkit.Material;

/** Gear slots, shown as armour pieces in the loadout menu. */
public enum GearSlot {

    HEAD("アタマ", Material.LEATHER_HELMET, 12),
    CLOTHING("フク", Material.LEATHER_CHESTPLATE, 14),
    SHOES("クツ", Material.LEATHER_BOOTS, 16);

    private final String displayName;
    private final Material icon;
    private final int menuSlot;

    GearSlot(String displayName, Material icon, int menuSlot) {
        this.displayName = displayName;
        this.icon = icon;
        this.menuSlot = menuSlot;
    }

    public String displayName() {
        return displayName;
    }

    public Material icon() {
        return icon;
    }

    public int menuSlot() {
        return menuSlot;
    }
}
