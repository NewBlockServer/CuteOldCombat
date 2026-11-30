package me.liuyingowo.oldcombat.nms.impl.v26_3;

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
 *   <li>The hook hit goes through a real damage event ({@code LivingEntity#hurtServer}):
 *       the victim gets the 10-tick hurt animation, the hurt window and the damage
 *       event's own knockback. Never apply knockback outside the event — that skips the
 *       hurt coverage and allows crit abuse.</li>
 *   <li>A 0-damage tag ({@code fishing_rod.damage: 0}) emulates 1.8
 *       {@code attackEntityFrom(0)}: ignored while the target is in the second half of
 *       its hurt window, otherwise it sets the 10-tick hurt animation and the window.</li>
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
            if (damage > 0.0D && level instanceof ServerLevel) {
                // A hook hit must always register, even while the victim is still inside
                // its hurt window (otherwise the rod just passes through during a fight).
                // Clear the window for this one damage event — hurtServer then owns the
                // whole hit: hurtTime = 10, the fresh hurt window and the knockback.
                int previousCooldown = living.damageCooldownTime;
                living.damageCooldownTime = 0;
                if (!living.hurtServer((ServerLevel) level, source, (float) damage)) {
                    // rejected (cancelled / no damage): never leave a zeroed hurt state
                    living.damageCooldownTime = previousCooldown;
                }
            } else if (damage <= 0.0D) {
                // 0-damage tag (1.8 vanilla attackEntityFrom(0)): ignored while the
                // target is in the second half of its hurt window, otherwise it still
                // sets the 10-tick hurt animation and the hurt window.
                if ((float) living.damageCooldownTime
                        <= (float) living.invulnerableDuration / 2.0F) {
                    living.lastHurt = 0.0F;
                    living.damageCooldownTime = living.invulnerableDuration;
                    living.hurtTime = living.hurtDuration = 10;
                }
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
