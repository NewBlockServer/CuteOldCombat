package me.liuyingowo.oldcombat.nms.adapter;

import net.bytebuddy.agent.builder.AgentBuilder;
import org.bukkit.entity.Player;

public interface NmsAdapter {

    AgentBuilder apply(AgentBuilder agentBuilder, java.util.logging.Logger logger);

    void applyLegacyAttackSpeed(Player player, double speed);

    void restoreLegacyAttackSpeed(Player player);

    /** Effective ATTACK_SPEED value (diagnostics only; -1 when unavailable). */
    double getAttackSpeed(Player player);

    void applyLegacyEntityInteractionRange(Player player, double range);

    void restoreLegacyEntityInteractionRange(Player player);

    /** Effective ENTITY_INTERACTION_RANGE value (-1 when unavailable). */
    default double getEntityInteractionRange(Player player) {
        return -1.0D;
    }

    /** Base ENTITY_INTERACTION_RANGE value (-1 when unavailable). */
    default double getEntityInteractionRangeBase(Player player) {
        return -1.0D;
    }

    /**
     * 1.8 melee hitbox: the target's bounding box was inflated by 0.1 for the attack ray
     * trace. Versions with the {@code minecraft:attack_range} component (26.x) add it to
     * the sword; older versions return false and keep vanilla behaviour.
     *
     * @return true when the item stack was modified
     */
    default boolean applyLegacyAttackRange(org.bukkit.inventory.ItemStack item,
                                           double maxReach, double maxCreativeReach, double hitboxMargin) {
        return applyLegacyAttackRange(item, maxReach, hitboxMargin);
    }

    default boolean applyLegacyAttackRange(org.bukkit.inventory.ItemStack item,
                                           double maxReach, double hitboxMargin) {
        return false;
    }

    /**
     * Remove the legacy attack-range component, but only when it still matches the
     * {@code maxReach}/{@code hitboxMargin} we applied (never strip a custom value).
     *
     * @return true when the item stack was modified
     */
    default boolean restoreLegacyAttackRange(org.bukkit.inventory.ItemStack item,
                                             double maxReach, double hitboxMargin) {
        return false;
    }
}
