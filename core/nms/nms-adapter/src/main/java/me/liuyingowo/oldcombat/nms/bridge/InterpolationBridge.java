package me.liuyingowo.oldcombat.nms.bridge;

import me.liuyingowo.oldcombat.nms.Inject;

import java.util.UUID;

/**
 * Controls the 26.4+ {@code SteppedInterpolationTracker#getPositionPath} hook.
 *
 * <p>Disabled by default so modern 1.9+/26.4 PvP modes (e.g. Netherite Pot, Diamond Pot,
 * Crystal) keep vanilla stepped interpolation packets untouched. When enabled, it also
 * respects {@link #onlyLegacyPlayers} (default {@code true}) so only 1.8.8 fighters are
 * affected in per-player mode.</p>
 */
@Inject(type = Inject.InjectType.BRIDGE)
public final class InterpolationBridge {

    public static volatile boolean linearPlayerPath = false;
    public static volatile boolean onlyLegacyPlayers = true;

    private InterpolationBridge() {}

    public static boolean shouldFlatten(UUID playerId) {
        if (!linearPlayerPath) {
            return false;
        }
        return !onlyLegacyPlayers || LegacyCombatBridge.isLegacy(playerId);
    }
}
