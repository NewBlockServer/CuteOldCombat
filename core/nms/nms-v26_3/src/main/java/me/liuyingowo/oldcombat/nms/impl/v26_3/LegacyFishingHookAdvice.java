package me.liuyingowo.oldcombat.nms.impl.v26_3;

import io.papermc.paper.event.entity.EntityKnockbackEvent;
import me.liuyingowo.oldcombat.nms.adapter.AgentPatch;
import me.liuyingowo.oldcombat.nms.bridge.FishingRodBridge;
import me.liuyingowo.oldcombat.nms.bridge.LegacyPlayerBridge;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.matcher.ElementMatchers;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 1.8.8 fishing rod for PvP practice servers.
 *
 * <ul>
 *   <li>The hook hit applies a normal damage hit (configurable; default 1.0) plus the
 *       1.8 0.4 knockback, and can clear the victim's hurt window so it always tags.</li>
 *   <li>Reeling the hook in keeps the modern pull and adds the 1.8 vertical
 *       {@code sqrt(distance) * 0.08}.</li>
 *   <li>Hooking a living entity uses the 1.8 rod durability of 3 instead of 5.</li>
 * </ul>
 *
 * <p><b>Important:</b> inlined advice must not call helper methods on this class (the
 * server class loader cannot see plugin classes). Only injected bridges
 * ({@link LegacyPlayerBridge}, {@link FishingRodBridge}) and NMS types are referenced.</p>
 */
public final class LegacyFishingHookAdvice {

    private LegacyFishingHookAdvice() {
    }

    public static AgentPatch patch() {
        return (agentBuilder, logger) -> agentBuilder
                .type(ElementMatchers.named(FishingHook.class.getName()))
                .transform((builder, typeDescription, classLoader, javaModule, protectionDomain) -> builder
                        .visit(Advice.to(HookEntitySubAdvice.class)
                                .on(ElementMatchers.named("setHookedEntity")
                                        .and(ElementMatchers.takesArguments(Entity.class))))
                        .visit(Advice.to(PullEntitySubAdvice.class)
                                .on(ElementMatchers.named("pullEntity")
                                        .and(ElementMatchers.takesArguments(Entity.class))))
                        .visit(Advice.to(RetrieveSubAdvice.class)
                                .on(ElementMatchers.named("retrieve")
                                        .and(ElementMatchers.takesArguments(ItemStack.class, InteractionHand.class))))
                );
    }

    /** Hook contact: PvP-server-style damage + 1.8 knockback. */
    public static class HookEntitySubAdvice {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        public static boolean onEnter(@Advice.This FishingHook hook,
                                      @Advice.Argument(0) @Nullable Entity target) {
            if (target == null || !FishingRodBridge.enabled) {
                return false;
            }
            Entity owner = hook.getOwner();
            // inline per-player check (no helper calls: server loader cannot see this class)
            if (LegacyPlayerBridge.per_player) {
                if (!(owner instanceof Player)) {
                    return false;
                }
                if (!LegacyPlayerBridge.isTarget(((Player) owner).getUUID())) {
                    return false;
                }
            }
            if (owner == null) {
                return false;
            }
            Level level = hook.level();
            if (level.isClientSide() || !(target instanceof LivingEntity)) {
                return false;
            }
            LivingEntity living = (LivingEntity) target;
            if (living.isRemoved() || living.isDeadOrDying() || living.isInvulnerable()) {
                return false;
            }
            if (living instanceof Player) {
                Abilities abilities = ((Player) living).getAbilities();
                if (abilities.instabuild || abilities.invulnerable || ((Player) living).isSpectator()) {
                    return false;
                }
            }

            DamageSource source = hook.damageSources().thrown(hook, owner);
            double damage = FishingRodBridge.damage;
            if (FishingRodBridge.ignoreInvulnerability) {
                // PvP rod tags should register even if the victim was just hit.
                living.damageCooldownTime = 0;
            }
            if (damage > 0.0D && level instanceof ServerLevel) {
                living.hurtServer((ServerLevel) level, source, (float) damage);
            }
            if (FishingRodBridge.knockback) {
                // Goes through the 8-arg LivingEntity#knockback, so the per-player
                // LegacyKnockbackAdvice still owns the actual 1.8 formula.
                living.knockback(
                        FishingRodBridge.knockbackStrength,
                        owner.getX() - living.getX(),
                        owner.getZ() - living.getZ(),
                        source,
                        (float) damage,
                        owner,
                        EntityKnockbackEvent.Cause.ENTITY_ATTACK
                );
            }

            // PvP-server rod behaviour for players: damage/knockback only, but the hook
            // must NOT stick to the player and must NOT reel them back. Skipping the
            // original setHookedEntity keeps hookedIn == null, so pullEntity/retrieve
            // have nothing to pull. Other living entities keep the normal behaviour.
            return target instanceof Player;
        }
    }

    public static class PullEntitySubAdvice {
        @Advice.OnMethodExit
        public static void onExit(@Advice.This FishingHook hook,
                                  @Advice.Argument(0) Entity entity) {
            Entity owner = hook.getOwner();
            if (LegacyPlayerBridge.per_player) {
                if (!(owner instanceof Player)) {
                    return;
                }
                if (!LegacyPlayerBridge.isTarget(((Player) owner).getUUID())) {
                    return;
                }
            }
            if (owner == null || !entity.canSimulateMovement()) {
                return;
            }
            double dx = owner.getX() - hook.getX();
            double dy = owner.getY() - hook.getY();
            double dz = owner.getZ() - hook.getZ();
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);

            // Modern pullEntity already added (dx, dy, dz) * 0.1. 1.8 also adds the
            // vertical sqrt(distance) * 0.08 on top of that.
            Vec3 movement = entity.getDeltaMovement();
            entity.setDeltaMovement(movement.x, movement.y + Math.sqrt(distance) * 0.08D, movement.z);
        }
    }

    public static class RetrieveSubAdvice {
        @Advice.OnMethodExit
        public static void onExit(@Advice.This FishingHook hook,
                                  @Advice.FieldValue("hookedIn") @Nullable Entity hooked,
                                  @Advice.Return(readOnly = false) int returnValue) {
            if (!(hooked instanceof LivingEntity)) {
                return;
            }
            Entity owner = hook.getOwner();
            if (LegacyPlayerBridge.per_player) {
                if (!(owner instanceof Player)) {
                    return;
                }
                if (!LegacyPlayerBridge.isTarget(((Player) owner).getUUID())) {
                    return;
                }
            }
            // 1.8: EntityFishHook#handleHookRetraction returns 3 for a caught entity
            // (modern returns 5).
            returnValue = 3;
        }
    }
}
