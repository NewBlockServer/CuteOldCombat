package me.liuyingowo.oldcombat.module;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import me.liuyingowo.oldcombat.nms.bridge.FishingRodBridge;
import me.liuyingowo.oldcombat.nms.bridge.LegacyPlayerBridge;
import me.liuyingowo.oldcombat.util.Schedulers;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 1.8 fishing-rod cast feel for legacy players.
 *
 * <p>The 1.9+ rewrite changed two things that make the rod feel much slower in 1.8.8
 * fights:</p>
 * <ul>
 *   <li><b>Launch velocity.</b> 1.8 normalizes the look direction, adds the
 *       {@code 0.0075} gaussian inaccuracy and multiplies by <b>1.5</b>. The rewritten
 *       hook only ends up around {@code 1.1}, roughly 73% of the 1.8 speed.</li>
 *   <li><b>Gravity.</b> 1.8 uses {@code 0.04} per tick, the rewritten hook {@code 0.03},
 *       so the arc is flatter and the bobber drifts out much slower than players
 *       remember.</li>
 * </ul>
 *
 * <p>This listener restores both, only for legacy (1.8.8) shooters: the launch formula
 * runs on {@link PlayerFishEvent.State#FISHING}, and a per-hook entity scheduler task
 * applies the missing {@code 0.01} gravity while the bobber is in the air. Mirrors
 * OldCombatMechanics' {@code ModuleFishingRodVelocity} math.</p>
 */
public final class LegacyFishingRodVelocity implements Listener {

    /** 1.8 default launch speed; configurable through {@code fishing_rod.cast-speed}. */
    private static final double DEFAULT_CAST_SPEED = 1.5D;
    private static final double INACCURACY = 0.007499999832361937D;
    /** 1.8 hook gravity. */
    private static final double LEGACY_GRAVITY = 0.04D;
    /** Rewritten (1.9+) hook gravity. */
    private static final double REWRITTEN_GRAVITY = 0.03D;

    private final JavaPlugin plugin;
    /** Active per-hook gravity tasks, keyed by hook UUID for clean shutdown. */
    private final Map<UUID, ScheduledTask> activeTasks = new ConcurrentHashMap<>();

    public LegacyFishingRodVelocity(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.FISHING
                || !plugin.getConfig().getBoolean("enable", true)) {
            return;
        }
        Player player = event.getPlayer();
        if (player == null || !applies(player.getUniqueId())) {
            return;
        }
        FishHook hook = event.getHook();
        if (hook == null) {
            return;
        }
        if (plugin.getConfig().getBoolean("fishing_rod.legacy-cast-velocity", true)) {
            hook.setVelocity(legacyCastVelocity(player));
        }
        if (plugin.getConfig().getBoolean("fishing_rod.legacy-gravity", true)) {
            startHookGravityTask(hook, player.getUniqueId());
        }
    }

    /** Per-player mode: only 1.8.8 targets; global mode: the admin's 1.8 switch. */
    private boolean applies(UUID ownerId) {
        if (ownerId == null) {
            return false;
        }
        if (LegacyPlayerBridge.per_player) {
            return LegacyPlayerBridge.isTarget(ownerId);
        }
        return plugin.getConfig().getBoolean("legacy_combat.enabled", true);
    }

    /** Exact 1.8 {@code EntityFishHook#handleHookCasting(x, y, z, 1.5F, 1.0F)} result. */
    private Vector legacyCastVelocity(Player player) {
        double yaw = Math.toRadians(player.getLocation().getYaw());
        double pitch = Math.toRadians(player.getLocation().getPitch());
        double x = -Math.sin(yaw) * Math.cos(pitch) * 0.4D;
        double z = Math.cos(yaw) * Math.cos(pitch) * 0.4D;
        double y = -Math.sin(pitch) * 0.4D;
        double length = Math.sqrt(x * x + y * y + z * z);
        if (length <= 0.0D) {
            return new Vector(0.0D, 0.0D, 0.0D);
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        x = x / length + random.nextGaussian() * INACCURACY;
        y = y / length + random.nextGaussian() * INACCURACY;
        z = z / length + random.nextGaussian() * INACCURACY;
        double speed = plugin.getConfig().getDouble("fishing_rod.cast-speed", DEFAULT_CAST_SPEED);
        // 1.8 is 1.5; 1.8 PvP servers often run 1.6-2.0 for a snappier rod
        speed = Math.max(0.5D, Math.min(5.0D, speed));
        return new Vector(x * speed, y * speed, z * speed);
    }

    /**
     * The rewritten hook subtracts gravity before moving and then applies 0.92 drag, so
     * the 1.8-vs-modern difference ({@code 0.01}) is subtracted directly each tick on the
     * hook's own region thread.
     */
    private void startHookGravityTask(FishHook hook, UUID ownerId) {
        UUID hookId = hook.getUniqueId();
        ScheduledTask task = Schedulers.entityTimer(
                plugin,
                hook,
                1L,
                1L,
                () -> activeTasks.remove(hookId),
                scheduled -> {
                    if (!plugin.isEnabled()
                            || !plugin.getConfig().getBoolean("fishing_rod.legacy-gravity", true)
                            || hook.isDead() || !hook.isValid() || hook.isOnGround()
                            || hook.isInWater() || hook.getHookedEntity() != null
                            || !applies(ownerId)) {
                        scheduled.cancel();
                        activeTasks.remove(hookId, scheduled);
                        return;
                    }
                    Vector velocity = hook.getVelocity();
                    velocity.setY(velocity.getY() - (LEGACY_GRAVITY - REWRITTEN_GRAVITY));
                    hook.setVelocity(velocity);
                }
        );
        if (task != null) {
            ScheduledTask previous = activeTasks.put(hookId, task);
            if (previous != null && previous != task) {
                Schedulers.cancel(previous);
            }
        }
    }

    /** Plugin disable: drop every tracked bobber and stop every task. */
    public void shutdown() {
        for (ScheduledTask task : activeTasks.values()) {
            Schedulers.cancel(task);
        }
        activeTasks.clear();
        FishingRodBridge.clearHits();
    }
}
