package me.liuyingowo.oldcombat.nms.bridge;

import me.liuyingowo.oldcombat.nms.Inject;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-player 1.8.8 fishing-rod hit settings, written by {@code BridgeSync} from
 * {@code fishing_rod.*} in config.yml and read by the inlined NMS advice.
 *
 * <p>Kept as an injected bridge class so the server class loader can see it (advice
 * code must not reference plugin classes).</p>
 */
@Inject(type = Inject.InjectType.BRIDGE)
public final class FishingRodBridge {

    public static volatile boolean enabled = true;
    /**
     * Damage dealt when the hook hits a living target (0 = 1.8 vanilla zero-damage tag).
     *
     * <p>The hit is a real damage event: hurt animation, hurt window and knockback all
     * come from {@code LivingEntity#hurtServer}. There is deliberately no separate
     * knockback setting — applying knockback outside the event skipped the hurt coverage
     * and allowed crit abuse.</p>
     */
    public static volatile double damage = 1.0D;

    /**
     * Minimum ticks between two rod hits from the same shooter (0 = no limit). Without
     * this the rod can spam-tag the same victim every cast (damage + knockback + a fresh
     * hurt window) and make it look like a rod combo.
     */
    public static volatile long hitCooldownTicks = 10L;

    /** Shooter UUID -> level game time of their last accepted rod hit. */
    private static final Map<UUID, Long> LAST_HIT = new ConcurrentHashMap<>();

    private FishingRodBridge() {
    }

    /**
     * Rate limit per shooter. Called from the inlined advice with the hook owner's UUID;
     * {@code true} means the hit may proceed. The server class loader can call this
     * bridge method because the bridge class is injected into it.
     */
    public static boolean allowHit(UUID attacker, long gameTime) {
        long cooldown = hitCooldownTicks;
        if (cooldown <= 0L || attacker == null) {
            return true;
        }
        Long last = LAST_HIT.get(attacker);
        if (last != null && gameTime - last < cooldown) {
            return false;
        }
        if (LAST_HIT.size() > 2048) {
            LAST_HIT.clear();       // safety valve for long uptimes
        }
        LAST_HIT.put(attacker, gameTime);
        return true;
    }

    public static void clearHits() {
        LAST_HIT.clear();
    }
}
