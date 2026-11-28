package jp.splatoon;

import java.util.EnumMap;
import java.util.Map;

/** A player's selected weapon and three gear pieces. */
public final class Loadout {

    private WeaponType weapon = WeaponType.DEFAULT;
    private final EnumMap<GearSlot, GearAbility> gear = new EnumMap<>(GearSlot.class);

    public Loadout() {
        gear.put(GearSlot.HEAD, GearAbility.INK_SAVER_MAIN);
        gear.put(GearSlot.CLOTHING, GearAbility.INK_RECOVERY);
        gear.put(GearSlot.SHOES, GearAbility.RUN_SPEED);
    }

    public WeaponType weapon() {
        return weapon;
    }

    public void weapon(WeaponType weapon) {
        if (weapon != null) {
            this.weapon = weapon;
        }
    }

    public GearAbility gear(GearSlot slot) {
        return gear.getOrDefault(slot, GearAbility.INK_SAVER_MAIN);
    }

    public void gear(GearSlot slot, GearAbility ability) {
        if (slot != null && ability != null) {
            gear.put(slot, ability);
        }
    }

    public Map<GearSlot, GearAbility> gear() {
        return java.util.Collections.unmodifiableMap(gear);
    }

    public int count(GearAbility ability) {
        int total = 0;
        for (GearAbility equipped : gear.values()) {
            if (equipped == ability) {
                total++;
            }
        }
        return total;
    }

    public Loadout copy() {
        Loadout copy = new Loadout();
        copy.weapon = weapon;
        copy.gear.clear();
        copy.gear.putAll(gear);
        return copy;
    }
}
