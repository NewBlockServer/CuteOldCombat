package me.liuyingowo.oldcombat.player;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import me.liuyingowo.oldcombat.module.LegacyAttributeModule;
import me.liuyingowo.oldcombat.module.LegacySwordRangeModule;
import me.liuyingowo.oldcombat.module.SwordBlockingModule;
import me.liuyingowo.oldcombat.nms.bridge.LegacyPlayerBridge;
import me.liuyingowo.oldcombat.util.Schedulers;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Owns all per-player 1.8.8 state: the target list, attribute refresh tasks and
 * sword-blocking/unblocking. The plugin main class only wires this manager and the
 * modules; it no longer keeps player bookkeeping itself.
 */
public final class LegacyPlayerManager {

    private final JavaPlugin plugin;
    private final LegacyAttributeModule attributeModule;
    private final SwordBlockingModule swordBlockingModule;
    private final LegacySwordRangeModule swordRangeModule;

    /**
     * One repeating re-assert per 1.8.8 fighter. Other plugins / respawns /
     * dimension changes may recalculate or reset ATTACK_SPEED; the fight must keep
     * its 100x attack speed for as long as the player is a target.
     */
    private final Map<UUID, ScheduledTask> attributeTasks = new ConcurrentHashMap<>();

    public LegacyPlayerManager(JavaPlugin plugin,
                               LegacyAttributeModule attributeModule,
                               SwordBlockingModule swordBlockingModule,
                               LegacySwordRangeModule swordRangeModule) {
        this.plugin = plugin;
        this.attributeModule = attributeModule;
        this.swordBlockingModule = swordBlockingModule;
        this.swordRangeModule = swordRangeModule;
    }

    /**
     * Switch every NMS patch into per-player mode. Players in the legacy set get the
     * full 1.8 suite, everyone else is restored to vanilla attributes / inventory.
     */
    public void setPerPlayerMode(boolean perPlayer) {
        if (!plugin.isEnabled()) {
            return;
        }
        LegacyPlayerBridge.per_player = perPlayer;
        if (!perPlayer) {
            stopAllAttributeRefresh();
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            Schedulers.runOnEntity(plugin, player, () -> {
                if (!player.isOnline()) {
                    return;
                }
                boolean target = LegacyPlayerBridge.isTarget(player.getUniqueId());
                applyAttributes(player);
                if (!perPlayer || target) {
                    applyBlocking(player);
                } else {
                    sweepBlocking(player);
                }
                refreshSwordRange(player);
                if (perPlayer && target) {
                    startAttributeRefresh(player);
                } else {
                    stopAttributeRefresh(player.getUniqueId());
                }
            });
        }
    }

    /** Enable / disable the complete 1.8 suite for one player. */
    public void setLegacyMode(Player player, boolean legacy) {
        if (player == null) {
            return;
        }
        setLegacyMode(player.getUniqueId(), legacy);
    }

    /**
     * UUID overload used to clean up fighters that went offline before the match ended;
     * the target list is updated even when there is no online player to restore.
     */
    public void setLegacyMode(UUID uuid, boolean legacy) {
        // Never touch global mode: without the per-player switch the server admin's
        // config owns every player, and clearing one fighter must not strip the whole
        // server (sword components / attributes).
        if (uuid == null || !plugin.isEnabled()) {
            return;
        }
        try {
            if (!LegacyPlayerBridge.per_player) {
                return;
            }
            LegacyPlayerBridge.setTarget(uuid, legacy);
        } catch (Throwable t) {
            plugin.getLogger().warning("[Legacy] 访问 LegacyPlayerBridge 失败: " + t);
            t.printStackTrace();
            throw t;
        }
        if (!legacy) {
            stopAttributeRefresh(uuid);
        }
        Player player = Bukkit.getPlayer(uuid);
        if (player == null) {
            return;
        }
        Schedulers.runOnEntity(plugin, player, () -> {
            if (!player.isOnline()) {
                return;
            }
            boolean currentLegacy = LegacyPlayerBridge.per_player && LegacyPlayerBridge.isTarget(uuid);
            applyAttributes(player);
            if (currentLegacy) {
                applyBlocking(player);
                refreshSwordRange(player);
                startAttributeRefresh(player);
            } else {
                sweepBlocking(player);
                sweepSwordRange(player);
                stopAttributeRefresh(uuid);
            }
        });
    }

    public boolean isLegacy(Player player) {
        return player != null && LegacyPlayerBridge.applies(player.getUniqueId());
    }

    /** Remove every legacy player and restore their vanilla state. */
    public void clearAll() {
        stopAllAttributeRefresh();
        LegacyPlayerBridge.clearTargets();
        if (!LegacyPlayerBridge.per_player) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            Schedulers.runOnEntity(plugin, player, () -> {
                if (!player.isOnline()) {
                    return;
                }
                applyAttributes(player);
                sweepBlocking(player);
                sweepSwordRange(player);
            });
        }
    }

    /** Plugin shutdown: drop the target list and stop every task. */
    public void shutdown() {
        stopAllAttributeRefresh();
        LegacyPlayerBridge.clearTargets();
        LegacyPlayerBridge.per_player = false;
    }

    private void applyAttributes(Player player) {
        if (attributeModule == null) {
            return;
        }
        try {
            attributeModule.applyAttributes(player);
        } catch (Throwable t) {
            plugin.getLogger().warning("[Legacy] 应用 1.8.8 属性失败(" + player.getName() + "): " + t);
            t.printStackTrace();
        }
    }

    private void refreshSwordRange(Player player) {
        if (swordRangeModule == null) {
            return;
        }
        try {
            swordRangeModule.refresh(player);
        } catch (Throwable t) {
            plugin.getLogger().warning("[Legacy] 刷新 1.8.8 剑命中框失败(" + player.getName() + "): " + t);
        }
    }

    private void sweepSwordRange(Player player) {
        if (swordRangeModule == null) {
            return;
        }
        try {
            swordRangeModule.sweep(player);
        } catch (Throwable t) {
            plugin.getLogger().warning("[Legacy] 清理 1.8.8 剑命中框失败(" + player.getName() + "): " + t);
        }
    }

    private void applyBlocking(Player player) {
        if (swordBlockingModule == null) {
            return;
        }
        try {
            swordBlockingModule.applyBlocking(player);
        } catch (Throwable t) {
            plugin.getLogger().warning("[Legacy] 应用剑格挡失败(" + player.getName() + "): " + t);
            t.printStackTrace();
        }
    }

    private void sweepBlocking(Player player) {
        if (swordBlockingModule == null) {
            return;
        }
        try {
            swordBlockingModule.sweepBlocking(player);
        } catch (Throwable t) {
            plugin.getLogger().warning("[Legacy] 清理剑格挡失败(" + player.getName() + "): " + t);
            t.printStackTrace();
        }
    }

    private void startAttributeRefresh(Player player) {
        UUID uuid = player.getUniqueId();
        if (attributeTasks.containsKey(uuid) || !plugin.isEnabled()) {
            return;
        }
        try {
            ScheduledTask task = Schedulers.entityTimer(
                    plugin,
                    player,
                    20L,
                    20L,
                    () -> attributeTasks.remove(uuid),
                    scheduled -> {
                        if (!player.isOnline() || !plugin.isEnabled() || attributeModule == null
                                || !LegacyPlayerBridge.per_player
                                || !LegacyPlayerBridge.isTarget(uuid)) {
                            scheduled.cancel();
                            attributeTasks.remove(uuid, scheduled);
                            return;
                        }
                        try {
                            attributeModule.applyAttributes(player);
                            refreshSwordRange(player);
                        } catch (Throwable t) {
                            plugin.getLogger().warning("[Legacy] 刷新 1.8.8 属性失败(" + player.getName() + "): " + t);
                            scheduled.cancel();
                            attributeTasks.remove(uuid, scheduled);
                        }
                    }
            );
            if (task != null) {
                ScheduledTask previous = attributeTasks.put(uuid, task);
                if (previous != null && previous != task) {
                    Schedulers.cancel(previous);
                }
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("[Legacy] 无法启动 1.8.8 属性刷新: " + t);
        }
    }

    private void stopAttributeRefresh(UUID uuid) {
        ScheduledTask task = attributeTasks.remove(uuid);
        Schedulers.cancel(task);
    }

    private void stopAllAttributeRefresh() {
        for (ScheduledTask task : attributeTasks.values()) {
            Schedulers.cancel(task);
        }
        attributeTasks.clear();
    }
}
