package me.liuyingowo.oldcombat.nms.impl.v26_4;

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
    private static final NamespacedKey LEGACY_ATTACK_RANGE_KEY = new NamespacedKey("cuteoldcombat", "legacy_attack_range");

    private static final List<AgentPatch> PATCHES = List.of(
            LegacyAttackAdvice.patch(),
            LegacyDamageAdvice.patch(),
            LegacyKnockbackAdvice.patch(),
            LegacySoundEffectAdvice.patch(),
            LegacySwordBlockAdvice.patch(),
            LegacyFishingHookAdvice.patch(),
            PlayerInterpolationAdvice.patch()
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

    @Override
    public double getEntityInteractionRange(org.bukkit.entity.Player player) {
        AttributeInstance instance = player != null ? player.getAttribute(Attribute.ENTITY_INTERACTION_RANGE) : null;
        return instance != null ? instance.getValue() : -1.0D;
    }

    @Override
    public double getEntityInteractionRangeBase(org.bukkit.entity.Player player) {
        AttributeInstance instance = player != null ? player.getAttribute(Attribute.ENTITY_INTERACTION_RANGE) : null;
        return instance != null ? instance.getBaseValue() : -1.0D;
    }

    /** 1.8 creative reach used by the vanilla attack_range default. */
    private static final float LEGACY_CREATIVE_REACH = 5.0F;

    @Override
    public boolean applyLegacyAttackRange(org.bukkit.inventory.ItemStack item,
                                          double maxReach, double hitboxMargin) {
        return applyLegacyAttackRange(item, maxReach, Math.max(LEGACY_CREATIVE_REACH, maxReach + 2.0D), hitboxMargin);
    }

    @Override
    public boolean applyLegacyAttackRange(org.bukkit.inventory.ItemStack item,
                                          double maxReach, double maxCreativeReach, double hitboxMargin) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        try {
            io.papermc.paper.datacomponent.item.AttackRange current =
                    item.getData(io.papermc.paper.datacomponent.DataComponentTypes.ATTACK_RANGE);
            boolean owned = hasLegacyAttackRangeTag(item);
            if (current != null && !owned) {
                // custom items (spears / CrazyGames weapons / custom-edited swords) keep their own value
                return false;
            }
            float desiredReach = (float) maxReach;
            float desiredCreativeReach = (float) Math.max(LEGACY_CREATIVE_REACH, maxCreativeReach);
            float desiredMargin = (float) hitboxMargin;
            if (current != null && owned
                    && Math.abs(current.maxReach() - desiredReach) <= 1.0E-4F
                    && Math.abs(current.maxCreativeReach() - desiredCreativeReach) <= 1.0E-4F
                    && Math.abs(current.hitboxMargin() - desiredMargin) <= 1.0E-4F) {
                return false;
            }
            if (!owned) {
                item.editMeta(meta -> meta.getPersistentDataContainer()
                        .set(LEGACY_ATTACK_RANGE_KEY, org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1));
            }
            // 1.8 inflated the target's bounding box by 0.1 before the attack ray trace;
            // modern swords carry no attack_range, so add the legacy one while following the player's reach.
            item.setData(io.papermc.paper.datacomponent.DataComponentTypes.ATTACK_RANGE,
                    io.papermc.paper.datacomponent.item.AttackRange.attackRange()
                            .minReach(0.0F)
                            .maxReach(desiredReach)
                            .minCreativeReach(0.0F)
                            .maxCreativeReach(desiredCreativeReach)
                            .hitboxMargin(desiredMargin)
                            .mobFactor(1.0F)
                            .build());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public boolean restoreLegacyAttackRange(org.bukkit.inventory.ItemStack item,
                                            double maxReach, double hitboxMargin) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        try {
            boolean owned = hasLegacyAttackRangeTag(item);
            io.papermc.paper.datacomponent.item.AttackRange current =
                    item.getData(io.papermc.paper.datacomponent.DataComponentTypes.ATTACK_RANGE);
            if (!owned) {
                if (current == null) {
                    return false;
                }
                // backwards compatibility: strip unmarked legacy component only on exact match
                if (Math.abs(current.maxReach() - maxReach) > 1.0E-4D
                        || Math.abs(current.hitboxMargin() - hitboxMargin) > 1.0E-4D) {
                    return false;
                }
                item.unsetData(io.papermc.paper.datacomponent.DataComponentTypes.ATTACK_RANGE);
                return true;
            }
            if (current != null) {
                item.unsetData(io.papermc.paper.datacomponent.DataComponentTypes.ATTACK_RANGE);
            }
            item.editMeta(meta -> meta.getPersistentDataContainer().remove(LEGACY_ATTACK_RANGE_KEY));
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean hasLegacyAttackRangeTag(org.bukkit.inventory.ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }
        var meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer()
                .has(LEGACY_ATTACK_RANGE_KEY, org.bukkit.persistence.PersistentDataType.BYTE);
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
