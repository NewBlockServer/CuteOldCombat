package me.liuyingowo.oldcombat.api;

import me.liuyingowo.oldcombat.CuteOldCombat;
import me.liuyingowo.oldcombat.loader.PatchInstaller;
import me.liuyingowo.oldcombat.nms.NmsManager;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Stable, reflection-friendly entry point for other plugins.
 *
 * <p>ModerArena loads this class through the CuteOldCombat plugin class loader and calls
 * the static methods below; it deliberately only uses Bukkit / JDK types so the call
 * signature never depends on NMS internals. If upstream CuteOldCombat is installed
 * without this class the caller simply disables its 1.8.8 kits.</p>
 */
public final class CuteOldCombatAPI {

    private CuteOldCombatAPI() {
    }

    /** True when the plugin is running and the NMS patches were actually installed. */
    public static boolean isAvailable() {
        CuteOldCombat plugin = CuteOldCombat.getInstance();
        return plugin != null && plugin.isEnabled()
                && PatchInstaller.hasTransformer()
                && NmsManager.isInstalled();
    }

    /**
     * Only patch the players explicitly enabled with {@link #setLegacy(Player, boolean)}.
     * Every other player keeps vanilla behaviour.
     */
    public static void setPerPlayerMode(boolean perPlayer) {
        CuteOldCombat plugin = CuteOldCombat.getInstance();
        if (plugin != null && plugin.isEnabled()) {
            plugin.setPerPlayerMode(perPlayer);
        }
    }

    /** Enable / disable the complete 1.8.8 combat suite for one player. */
    public static void setLegacy(Player player, boolean legacy) {
        CuteOldCombat plugin = CuteOldCombat.getInstance();
        if (plugin != null && plugin.isEnabled()) {
            plugin.setLegacyMode(player, legacy);
        }
    }

    /**
     * UUID overload for fighters that may already be offline (match end cleanup).
     * The target list is always updated; online players are also restored.
     */
    public static void setLegacy(UUID uuid, boolean legacy) {
        CuteOldCombat plugin = CuteOldCombat.getInstance();
        if (plugin != null && plugin.isEnabled()) {
            plugin.setLegacyMode(uuid, legacy);
        }
    }

    public static boolean isLegacy(Player player) {
        CuteOldCombat plugin = CuteOldCombat.getInstance();
        return plugin != null && plugin.isEnabled() && plugin.isLegacyMode(player);
    }

    /**
     * Remove every legacy player and restore vanilla attributes / sword components.
     * Per-player mode stays enabled so the next kit only touches its own fighters.
     */
    public static void clearAll() {
        CuteOldCombat plugin = CuteOldCombat.getInstance();
        if (plugin != null && plugin.isEnabled()) {
            plugin.clearLegacyPlayers();
        }
    }
}
