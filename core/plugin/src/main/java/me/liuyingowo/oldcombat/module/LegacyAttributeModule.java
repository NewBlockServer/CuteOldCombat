package me.liuyingowo.oldcombat.module;

import me.liuyingowo.oldcombat.nms.NmsManager;
import me.liuyingowo.oldcombat.nms.bridge.LegacyPlayerBridge;
import me.liuyingowo.oldcombat.util.Schedulers;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.java.JavaPlugin;

public class LegacyAttributeModule extends Module {

    public LegacyAttributeModule(JavaPlugin plugin) {
        super(plugin);
    }

    @Override
    public void onLoad() {
        initializeAttributes();
    }

    @Override
    public void onUnload() {
        for (var player : Bukkit.getOnlinePlayers()) {
            Schedulers.runOnEntity(plugin, player, () -> restoreAttributes(player));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        var player = event.getPlayer();
        Schedulers.entityLater(plugin, player, 1L, () -> applyAttributes(player));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        var player = event.getPlayer();
        Schedulers.entityLater(plugin, player, 1L, () -> applyAttributes(player));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        var player = event.getPlayer();
        Schedulers.entityLater(plugin, player, 1L, () -> applyAttributes(player));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerItemHeld(PlayerItemHeldEvent event) {
        var player = event.getPlayer();
        Schedulers.entityLater(plugin, player, 1L, () -> applyAttributes(player));
    }

    public void initializeAttributes() {
        if (plugin.getConfig().getBoolean("enable")) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                Schedulers.entity(plugin, player, () -> applyAttributes(player));
            }
        } else {
            for (Player player : Bukkit.getOnlinePlayers()) {
                Schedulers.entity(plugin, player, () -> restoreAttributes(player));
            }
        }
    }

    public void applyAttributes(Player player) {
        if (player == null || !NmsManager.isInstalled()) {
            return;
        }
        var adapter = NmsManager.getAdapter();
        var config = plugin.getConfig();

        // Per-player mode (ModerArena's 1.8.8 kits): only listed players get the legacy
        // attributes; everyone else is actively restored. Global mode keeps the config.
        boolean legacy = LegacyPlayerBridge.per_player
                ? LegacyPlayerBridge.isTarget(player.getUniqueId())
                : config.getBoolean("legacy_combat.enabled");

        if (legacy) {
            double reach = config.getDouble("legacy_combat.reach-range", 3.0D);
            if (reach <= 0.0D) {
                reach = 3.0D;
            }
            // 0 would mean an infinite attack delay; also accept the pre-rename key
            // (attack-speed) so an old server config never silently disables the fix.
            double attackSpeed = config.getDouble("legacy_combat.attack-cooldown", 100.0D);
            if (attackSpeed <= 0.0D) {
                attackSpeed = config.getDouble("legacy_combat.attack-speed", 100.0D);
            }
            if (attackSpeed <= 0.0D) {
                attackSpeed = 100.0D;
            }
            try {
                // Vanilla survival ENTITY_INTERACTION_RANGE is already 3.0. Do not clamp it back
                // to 3.0 when reach-range is default 3.0 or when a player's base value was
                // explicitly customized (via /attribute base set or ModerArena KitAttributes),
                // and never override Creative mode's built-in +2.0 reach modifier.
                double baseReach = adapter.getEntityInteractionRangeBase(player);
                boolean customBase = baseReach > 0.0D && Math.abs(baseReach - 3.0D) > 1.0E-4D;
                if (Math.abs(reach - 3.0D) <= 1.0E-4D
                        || customBase
                        || player.getGameMode() == org.bukkit.GameMode.CREATIVE) {
                    adapter.restoreLegacyEntityInteractionRange(player);
                } else {
                    adapter.applyLegacyEntityInteractionRange(player, reach);
                }
            } catch (Throwable t) {
                plugin.getLogger().warning("[Legacy] interaction-range 应用失败("
                        + player.getName() + "): " + t);
                t.printStackTrace();
            }
            try {
                adapter.applyLegacyAttackSpeed(player, attackSpeed);
            } catch (Throwable t) {
                plugin.getLogger().warning("[Legacy] attack-speed 应用失败("
                        + player.getName() + ", desired=" + attackSpeed + "): " + t);
                t.printStackTrace();
            }
            if (config.getBoolean("debug", false)) {
                // Ask the version-specific adapter for the value: the plugin module is
                // compiled against 1.20.6 where Attribute is a class, while 26.3 has an
                // interface, so it must never touch Attribute itself.
                plugin.getLogger().info("[Legacy] " + player.getName()
                        + " 1.8.8 attack-speed=" + adapter.getAttackSpeed(player));
            }
        } else {
            adapter.restoreLegacyEntityInteractionRange(player);
            adapter.restoreLegacyAttackSpeed(player);
        }
    }

    public void restoreAttributes(Player player) {
        if (player == null || !NmsManager.isInstalled()) {
            return;
        }
        var adapter = NmsManager.getAdapter();

        adapter.restoreLegacyEntityInteractionRange(player);
        adapter.restoreLegacyAttackSpeed(player);
    }
}
