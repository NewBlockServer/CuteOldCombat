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
}
