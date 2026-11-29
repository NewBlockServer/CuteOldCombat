package me.liuyingowo.oldcombat.nms.impl.v26_3;

import me.liuyingowo.oldcombat.nms.adapter.AgentPatch;
import me.liuyingowo.oldcombat.nms.adapter.NmsAdapter;
import net.bytebuddy.agent.builder.AgentBuilder;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.server.level.ServerPlayer;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.logging.Logger;

public final class NmsAdapterImpl implements NmsAdapter {

    private static final NamespacedKey ATTACK_KEY = new NamespacedKey("cuteoldcombat", "attack_speed");
    private static final NamespacedKey INTERACTION_KEY = new NamespacedKey("cuteoldcombat", "interaction_range");

    private static final List<AgentPatch> PATCHES = List.of(
            LegacyAttackAdvice.patch(),
            LegacyDamageAdvice.patch(),
            LegacyKnockbackAdvice.patch(),
            LegacySoundEffectAdvice.patch(),
            LegacySwordBlockAdvice.patch(),
            LegacyFishingHookAdvice.patch()
    );

    @Override
    public AgentBuilder apply(AgentBuilder agentBuilder, Logger logger) {
        return AgentPatch.applyAll(agentBuilder, logger, PATCHES);
    }

    @Override
    public void applyLegacyAttackSpeed(org.bukkit.entity.Player player, double speed) {
        applyAttribute(player, Attribute.ATTACK_SPEED, ATTACK_KEY, speed);
    }

    @Override
    public void restoreLegacyAttackSpeed(org.bukkit.entity.Player player) {
        removeAttribute(player, Attribute.ATTACK_SPEED, ATTACK_KEY);
    }

    @Override
    public double getAttackSpeed(org.bukkit.entity.Player player) {
        AttributeInstance instance = player != null ? player.getAttribute(Attribute.ATTACK_SPEED) : null;
        return instance != null ? instance.getValue() : -1.0D;
    }

    @Override
    public void applyLegacyEntityInteractionRange(org.bukkit.entity.Player player, double range) {
        applyAttribute(player, Attribute.ENTITY_INTERACTION_RANGE, INTERACTION_KEY, range);
    }

    @Override
    public void restoreLegacyEntityInteractionRange(org.bukkit.entity.Player player) {
        removeAttribute(player, Attribute.ENTITY_INTERACTION_RANGE, INTERACTION_KEY);
    }

    private void applyAttribute(Player player, Attribute attribute, NamespacedKey key, double desired) {
        if (player == null) {
            return;
        }
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            return;
        }

        AttributeModifier existing = null;
        for (AttributeModifier modifier : instance.getModifiers()) {
            if (modifier.getKey().equals(key)) {
                existing = modifier;
                break;
            }
        }
        // Already at the desired value: keep the modifier untouched. The periodic
        // re-assert then costs nothing and never spams attribute packets to the client.
        if (existing != null && Math.abs(instance.getValue() - desired) < 1.0E-6D) {
            // The value is already right; still re-send the snapshot. Some Leaf/Paper
            // timing paths drop the first attribute packet and the client HUD keeps the
            // 1.9 attack cooldown even though the server value is 100.
            syncClient(player);
            return;
        }
        if (existing != null) {
            instance.removeModifier(existing);
        }
        double delta = desired - instance.getValue();
        if (delta == 0.0D) {
            syncClient(player);
            return;
        }
        instance.addTransientModifier(new AttributeModifier(key, delta, AttributeModifier.Operation.ADD_NUMBER));
        syncClient(player);
    }

    /**
     * Force the attribute snapshot to the client. The server-side value is already
     * correct, but on some Paper forks (Leaf etc.) / timing paths the automatic dirty
     * sync is missed and the client HUD keeps the 1.9 attack cooldown.
     */
    private void syncClient(Player player) {
        if (!(player instanceof CraftPlayer craft)) {
            return;
        }
        try {
            ServerPlayer handle = craft.getHandle();
            if (handle.connection != null) {
                handle.connection.send(new ClientboundUpdateAttributesPacket(
                        handle.getId(), handle.getAttributes().getSyncableAttributes()));
            }
        } catch (Throwable ignored) {
            // a fork without the vanilla packet class must not break attribute application
        }
    }


    private void removeAttribute(Player player, Attribute attribute, NamespacedKey key) {
        if (player == null) {
            return;
        }
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) {
            for (AttributeModifier modifier : instance.getModifiers()) {
                if (modifier.getKey().equals(key)) {
                    instance.removeModifier(modifier);
                    syncClient(player);
                    return;
                }
            }
        }
    }
}
