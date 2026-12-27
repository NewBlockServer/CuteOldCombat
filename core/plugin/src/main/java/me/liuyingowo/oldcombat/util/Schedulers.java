package me.liuyingowo.oldcombat.util;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

import java.util.function.Consumer;

/**
 * Paper / Folia unified scheduler helper backed by {@code EntityScheduler}.
 */
public final class Schedulers {

    private Schedulers() {
    }

    public static boolean owns(Entity entity) {
        return entity != null && Bukkit.isOwnedByCurrentRegion(entity);
    }

    public static ScheduledTask entity(Plugin plugin, Entity entity, Runnable task) {
        if (plugin == null || !plugin.isEnabled() || entity == null || task == null) {
            return null;
        }
        return entity.getScheduler().run(plugin, t -> task.run(), null);
    }

    public static ScheduledTask entityLater(Plugin plugin, Entity entity, long delayTicks, Runnable task) {
        if (plugin == null || !plugin.isEnabled() || entity == null || task == null) {
            return null;
        }
        return entity.getScheduler().runDelayed(plugin, t -> task.run(), null, Math.max(1L, delayTicks));
    }

    public static ScheduledTask entityTimer(Plugin plugin,
                                            Entity entity,
                                            long delayTicks,
                                            long periodTicks,
                                            Runnable retired,
                                            Consumer<ScheduledTask> task) {
        if (plugin == null || !plugin.isEnabled() || entity == null || task == null) {
            return null;
        }
        return entity.getScheduler().runAtFixedRate(
                plugin,
                task,
                retired,
                Math.max(1L, delayTicks),
                Math.max(1L, periodTicks)
        );
    }

    /**
     * Run on the entity's owning region thread: immediately if the caller already owns
     * the entity, otherwise scheduled via {@code EntityScheduler}. During plugin disable
     * (when scheduling is unavailable), only executes if the caller already owns it.
     */
    public static void runOnEntity(Plugin plugin, Entity entity, Runnable task) {
        if (entity == null || task == null) {
            return;
        }
        if (owns(entity)) {
            task.run();
            return;
        }
        if (plugin != null && plugin.isEnabled()) {
            entity.getScheduler().run(plugin, t -> task.run(), null);
        }
    }

    public static void cancel(ScheduledTask task) {
        if (task != null) {
            try {
                task.cancel();
            } catch (Throwable ignored) {
            }
        }
    }
}
