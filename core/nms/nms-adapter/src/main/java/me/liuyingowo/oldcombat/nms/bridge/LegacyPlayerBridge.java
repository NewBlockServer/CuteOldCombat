package me.liuyingowo.oldcombat.nms.bridge;

import me.liuyingowo.oldcombat.nms.Inject;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared per-player switch for every NMS bridge.
 *
 * <p>Upstream CuteOldCombat only knows two states (globally on / globally off). This class
 * adds a third: {@link #per_player} = true means only the UUIDs in {@link #LEGACY_PLAYERS}
 * get legacy behaviour, everybody else keeps vanilla combat. ModerArena flips this on lazily
 * the first time a kit marked as 1.8.8 is used and then adds/removes the fighting players.</p>
 *
 * <p>The class is injected into the server class loader (see {@code NmsInjector}), so it must
 * only depend on JDK types. It is still readable from the plugin class loader through the
 * parent-first delegation, which is how the plugin API mutates the same static state the
 * inlined advices read.</p>
 */
@Inject(type = Inject.InjectType.BRIDGE)
public final class LegacyPlayerBridge {

    /** true = the legacy patches only affect {@link #LEGACY_PLAYERS}. */
    public static volatile boolean per_player = false;

    private static final Set<UUID> LEGACY_PLAYERS = ConcurrentHashMap.newKeySet();

    private LegacyPlayerBridge() {}

    public static boolean isTarget(UUID id) {
        return id != null && LEGACY_PLAYERS.contains(id);
    }

    /**
     * Global mode targets everybody; per-player mode only listed UUIDs. A {@code null}
     * id therefore means "vanilla" once per-player mode is active.
     */
    public static boolean applies(UUID id) {
        return !per_player || isTarget(id);
    }

    public static void setTarget(UUID id, boolean legacy) {
        if (id == null) {
            return;
        }
        if (legacy) {
            LEGACY_PLAYERS.add(id);
        } else {
            LEGACY_PLAYERS.remove(id);
        }
    }

    public static int targetCount() {
        return LEGACY_PLAYERS.size();
    }

    public static void clearTargets() {
        LEGACY_PLAYERS.clear();
    }
}
