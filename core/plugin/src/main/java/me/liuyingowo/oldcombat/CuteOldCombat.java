package me.liuyingowo.oldcombat;

import me.liuyingowo.oldcombat.command.ReloadCommand;
import me.liuyingowo.oldcombat.loader.InstrumentOperator;
import me.liuyingowo.oldcombat.loader.NmsInjector;
import me.liuyingowo.oldcombat.loader.PatchInstaller;
import me.liuyingowo.oldcombat.module.LegacyAttributeModule;
import me.liuyingowo.oldcombat.module.ModuleLoader;
import me.liuyingowo.oldcombat.module.SwordBlockingModule;
import me.liuyingowo.oldcombat.nms.bridge.LegacyPlayerBridge;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.lang.instrument.Instrumentation;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CuteOldCombat extends JavaPlugin {

    private static volatile CuteOldCombat instance;

    private Instrumentation instrumentation;
    private ModuleLoader loader;
    private ReloadCommand oldCombatCommand;
    private LegacyAttributeModule attributeModule;
    private SwordBlockingModule swordBlockingModule;
    /**
     * One repeating re-assert per 1.8.8 fighter. Other plugins / respawns /
     * dimension changes may recalculate or reset ATTACK_SPEED; the fight must keep
     * its 100x attack speed for as long as the player is a target.
     */
    private final Map<UUID, BukkitTask> attributeTasks = new ConcurrentHashMap<>();

    public static CuteOldCombat getInstance() {
        return instance;
    }

    @Override
    public void onLoad() {
        saveDefaultConfig();
        reloadConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();

        this.instrumentation = InstrumentOperator.getInstrumentation(getLogger());

        NmsInjector.injectIfNeeded(instrumentation, Bukkit.getServer().getClass().getClassLoader(), getLogger());
        PatchInstaller.install(instrumentation, getLogger(), getConfig());

        BridgeSync.syncKnockback(this);
        BridgeSync.syncLegacyCombat(this);
        BridgeSync.syncSound(this);
        BridgeSync.syncFishingRod(this);
    }

    @Override
    public void onEnable() {
        instance = this;
        oldCombatCommand = new ReloadCommand(this);

        this.loader = new ModuleLoader();
        attributeModule = new LegacyAttributeModule(this);
        swordBlockingModule = new SwordBlockingModule(this);
        loader.register(attributeModule);
        loader.register(swordBlockingModule);

        if (getConfig().getBoolean("enable")) {
            loader.enable(LegacyAttributeModule.class);
            loader.enable(SwordBlockingModule.class);
        }

        getLogger().info("Loaded Complete.");
    }

    @Override
    public void onDisable() {
        // drop the per-player list first so a plugin reload starts from a clean slate
        stopAllAttributeRefresh();
        LegacyPlayerBridge.clearTargets();
        LegacyPlayerBridge.per_player = false;
        instance = null;

        PatchInstaller.uninstall(instrumentation, getLogger());

        if (oldCombatCommand != null) {
            oldCombatCommand.unregister(this);
        }
        loader.shutdown();
        loader = null;
        attributeModule = null;
        swordBlockingModule = null;
        instrumentation = null;
    }

    /**
     * Switch every NMS patch into per-player mode. Called by ModerArena through the API;
     * players in the legacy set get the full 1.8 suite, everyone else is restored to
     * vanilla attributes / inventory immediately.
     */
    public void setPerPlayerMode(boolean perPlayer) {
        if (!isEnabled()) {
            return;
        }
        LegacyPlayerBridge.per_player = perPlayer;
        if (!perPlayer) {
            stopAllAttributeRefresh();
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (attributeModule != null) {
                try {
                    attributeModule.applyAttributes(player);
                } catch (Throwable t) {
                    getLogger().warning("[Legacy] 应用 1.8.8 属性失败(" + player.getName() + "): " + t);
                    t.printStackTrace();
                }
            }
            if (swordBlockingModule != null) {
                try {
                    if (!perPlayer || LegacyPlayerBridge.isTarget(player.getUniqueId())) {
                        swordBlockingModule.applyBlocking(player);
                    } else {
                        swordBlockingModule.sweepBlocking(player);
                    }
                } catch (Throwable t) {
                    getLogger().warning("[Legacy] 应用剑格挡失败(" + player.getName() + "): " + t);
                    t.printStackTrace();
                }
            }
            try {
                if (perPlayer && LegacyPlayerBridge.isTarget(player.getUniqueId())) {
                    startAttributeRefresh(player);
                } else {
                    stopAttributeRefresh(player.getUniqueId());
                }
            } catch (Throwable t) {
                getLogger().warning("[Legacy] 1.8.8 属性刷新任务失败(" + player.getName() + "): " + t);
                t.printStackTrace();
            }
        }
    }

    /**
     * Enable / disable the complete 1.8 suite for a single player. No-op for players
     * outside the server; safe to call repeatedly (every round re-applies the kit).
     */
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
        if (uuid == null || !isEnabled()) {
            return;
        }
        try {
            if (!LegacyPlayerBridge.per_player) {
                return;
            }
            LegacyPlayerBridge.setTarget(uuid, legacy);
        } catch (Throwable t) {
            getLogger().warning("[Legacy] 访问 LegacyPlayerBridge 失败: " + t);
            t.printStackTrace();
            throw t;
        }
        Player player = Bukkit.getPlayer(uuid);
        if (player == null) {
            return;
        }
        if (attributeModule != null) {
            try {
                attributeModule.applyAttributes(player);
            } catch (Throwable t) {
                getLogger().warning("[Legacy] 应用 1.8.8 属性失败(" + player.getName() + "): " + t);
                t.printStackTrace();
            }
        }
        if (swordBlockingModule != null) {
            try {
                if (legacy) {
                    swordBlockingModule.applyBlocking(player);
                } else {
                    swordBlockingModule.sweepBlocking(player);
                }
            } catch (Throwable t) {
                getLogger().warning("[Legacy] 应用剑格挡失败(" + player.getName() + "): " + t);
                t.printStackTrace();
            }
        }
        try {
            if (legacy) {
                startAttributeRefresh(player);
            } else {
                stopAttributeRefresh(uuid);
            }
        } catch (Throwable t) {
            getLogger().warning("[Legacy] 1.8.8 属性刷新任务失败(" + player.getName() + "): " + t);
            t.printStackTrace();
        }
    }

    /**
     * Re-assert ATTACK_SPEED / interaction range once per second while the player is a
     * 1.8.8 target. This also covers external resets that happen after the kit is handed
     * out (respawn, dimension change, other attribute plugins, ...). The module's own
     * events still handle immediate re-application.
     */
    private void startAttributeRefresh(Player player) {
        UUID uuid = player.getUniqueId();
        if (attributeTasks.containsKey(uuid)) {
            return;
        }
        try {
            // Bukkit scheduler (Paper / Leaf): the Folia region-scheduler API is not
            // present on every Paper fork, and referencing it broke setLegacyMode with
            // NoClassDefFoundError on Leaf. A normal repeating task is enough here.
            BukkitTask task = Bukkit.getScheduler().runTaskTimer(this, () -> {
                Player current = Bukkit.getPlayer(uuid);
                if (current == null || !isEnabled() || attributeModule == null
                        || !LegacyPlayerBridge.per_player
                        || !LegacyPlayerBridge.isTarget(uuid)) {
                    stopAttributeRefresh(uuid);
                    return;
                }
                try {
                    attributeModule.applyAttributes(current);
                } catch (Throwable t) {
                    getLogger().warning("[Legacy] 刷新 1.8.8 属性失败(" + current.getName() + "): " + t);
                    stopAttributeRefresh(uuid);
                }
            }, 20L, 20L);
            attributeTasks.put(uuid, task);
        } catch (Throwable t) {
            getLogger().warning("[Legacy] 无法启动 1.8.8 属性刷新: " + t);
        }
    }

    private void stopAttributeRefresh(UUID uuid) {
        BukkitTask task = attributeTasks.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }

    private void stopAllAttributeRefresh() {
        for (BukkitTask task : attributeTasks.values()) {
            try {
                task.cancel();
            } catch (Throwable ignored) {
            }
        }
        attributeTasks.clear();
    }

    public boolean isLegacyMode(Player player) {
        return player != null && LegacyPlayerBridge.applies(player.getUniqueId());
    }

    /** Remove every legacy player and restore their vanilla state (plugin shutdown). */
    public void clearLegacyPlayers() {
        stopAllAttributeRefresh();
        LegacyPlayerBridge.clearTargets();
        if (!LegacyPlayerBridge.per_player) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (attributeModule != null) {
                attributeModule.applyAttributes(player);
            }
            if (swordBlockingModule != null) {
                swordBlockingModule.sweepBlocking(player);
            }
        }
    }

    public void reload() {
        saveDefaultConfig();
        reloadConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();

        BridgeSync.syncKnockback(this);
        BridgeSync.syncLegacyCombat(this);
        BridgeSync.syncSound(this);
        BridgeSync.syncFishingRod(this);

        if (getConfig().getBoolean("enable")) {
            if (!PatchInstaller.hasTransformer()) {
                PatchInstaller.install(instrumentation, getLogger(), getConfig());
            }

            loader.reload(LegacyAttributeModule.class);
            loader.reload(SwordBlockingModule.class);
        } else {
            PatchInstaller.uninstall(instrumentation, getLogger());

            loader.disable(LegacyAttributeModule.class);
            loader.disable(SwordBlockingModule.class);
        }
    }
}