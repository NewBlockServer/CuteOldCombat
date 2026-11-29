package me.liuyingowo.oldcombat.nms.bridge;

import me.liuyingowo.oldcombat.nms.Inject;

import java.util.UUID;

@Inject(type = Inject.InjectType.BRIDGE)
public final class SoundBridge {

    public static volatile boolean disable_sweep = true;
    public static volatile boolean disable_attack = true;
    public static volatile boolean disable_knockback = true;
    public static volatile boolean disable_nodamage = true;

    private SoundBridge() {}

    /** In per-player mode only 1.8.8 fighters lose the modern attack sounds. */
    public static boolean appliesTo(UUID id) {
        return LegacyPlayerBridge.applies(id);
    }
}
