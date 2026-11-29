package me.liuyingowo.oldcombat.api;

import me.liuyingowo.oldcombat.loader.PatchInstaller;
import me.liuyingowo.oldcombat.nms.NmsManager;
import me.liuyingowo.oldcombat.player.LegacyPlayerManager;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Stable, reflection-friendly entry point for other plugins.
 *
 * <p>The plugin explicitly publishes its {@link LegacyPlayerManager} with
 * {@link #setApi(LegacyPlayerManager)} in {@code onEnable} and clears it in
 * {@code onDisable}; there is no static plugin singleton. ModerArena calls the static
 * methods below through the CuteOldCombat plugin class loader, so the signatures never
 * depend on NMS internals. If upstream CuteOldCombat is installed without this class
 * the caller simply disables its 1.8.8 kits.</p>
 */
public final class CuteOldCombatAPI {

    private static volatile LegacyPlayerManager manager;

    private CuteOldCombatAPI() {
    }

    /** Called by {@code CuteOldCombat#onEnable()}. */
    public static void setApi(LegacyPlayerManager playerManager) {
        manager = playerManager;
    }

    /** Called by {@code CuteOldCombat#onDisable()}. */
    public static void clearApi() {
        manager = null;
    }

    /** True when the plugin is running and the NMS patches were actually installed. */
    public static boolean isAvailable() {
        return manager != null
                && PatchInstaller.hasTransformer()
                && NmsManager.isInstalled();
    }

    /**
     * Only patch the players explicitly enabled with {@link #setLegacy(Player, boolean)}.
     * Every other player keeps vanilla behaviour.
     */
    public static void setPerPlayerMode(boolean perPlayer) {
        LegacyPlayerManager current = manager;
        if (current != null) {
            current.setPerPlayerMode(perPlayer);
        }
    }

    /** Enable / disable the complete 1.8.8 combat suite for one player. */
    public static void setLegacy(Player player, boolean legacy) {
        LegacyPlayerManager current = manager;
        if (current != null) {
            current.setLegacyMode(player, legacy);
        }
    }

    /**
     * UUID overload for fighters that may already be offline (match end cleanup).
     * The target list is always updated; online players are also restored.
     */
    public static void setLegacy(UUID uuid, boolean legacy) {
        LegacyPlayerManager current = manager;
        if (current != null) {
            current.setLegacyMode(uuid, legacy);
        }
    }

    public static boolean isLegacy(Player player) {
        LegacyPlayerManager current = manager;
        return current != null && current.isLegacy(player);
    }

    /**
     * Remove every legacy player and restore vanilla attributes / sword components.
     * Per-player mode stays enabled so the next kit only touches its own fighters.
     */
    public static void clearAll() {
        LegacyPlayerManager current = manager;
        if (current != null) {
            current.clearAll();
        }
    }
}
