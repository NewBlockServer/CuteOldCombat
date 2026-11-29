package me.liuyingowo.oldcombat.nms.bridge;

import me.liuyingowo.oldcombat.nms.Inject;

import java.util.UUID;

@Inject(type = Inject.InjectType.BRIDGE)
public final class LegacyCombatBridge {

    public static volatile boolean enabled = true;
    public static volatile boolean disable_sweep_attack = true;
    public static volatile boolean enable_legacy_damage = true;
    public static volatile boolean critical_while_sprinting = true;

    private LegacyCombatBridge() {}

    /**
     * Global mode honours {@link #enabled}; per-player mode (used by ModerArena's 1.8.8
     * kits) only checks the player list, so a 1.8.8 kit always gets the complete suite
     * even when the plugin's global toggles are off.
     */
    public static boolean isLegacy(UUID id) {
        return LegacyPlayerBridge.per_player ? LegacyPlayerBridge.isTarget(id) : enabled;
    }

    public static boolean sweepDisabled(UUID id) {
        return isLegacy(id) && (LegacyPlayerBridge.per_player || disable_sweep_attack);
    }

    public static boolean legacyDamage(UUID id) {
        return isLegacy(id) && (LegacyPlayerBridge.per_player || enable_legacy_damage);
    }

    public static boolean sprintCriticals(UUID id) {
        return isLegacy(id) && (LegacyPlayerBridge.per_player || critical_while_sprinting);
    }
}
