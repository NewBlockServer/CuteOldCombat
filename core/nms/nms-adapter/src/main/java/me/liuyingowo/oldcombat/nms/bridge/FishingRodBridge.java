package me.liuyingowo.oldcombat.nms.bridge;

import me.liuyingowo.oldcombat.nms.Inject;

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

    private FishingRodBridge() {
    }
}
