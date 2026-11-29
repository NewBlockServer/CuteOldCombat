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
    /** Damage dealt when the hook hits a living target (0 = 1.8 vanilla, no damage). */
    public static volatile double damage = 1.0D;
    public static volatile boolean knockback = true;
    public static volatile double knockbackStrength = 0.4D;
    /** Clear the victim's hurt window first so the hook always registers a hit. */
    public static volatile boolean ignoreInvulnerability = true;

    private FishingRodBridge() {
    }
}
