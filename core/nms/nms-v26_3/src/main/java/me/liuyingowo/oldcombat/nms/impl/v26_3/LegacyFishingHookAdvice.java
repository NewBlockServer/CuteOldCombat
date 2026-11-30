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
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 1.8.8 fishing rod for PvP practice servers.
 *
 * <ul>
 *   <li>The hook hit goes through a real damage event ({@code LivingEntity#hurtServer})
 *       so the victim gets the 10-tick hurt animation and the fresh hurt window; without
 *       that coverage the rod tag allowed crit abuse.</li>
 *   <li>1.8 hurt-window gate: the tag only lands in the first half of the victim's hurt
 *       window. Right after a sword hit the rod does nothing — no damage, no knockback
 *       (otherwise "hit then instantly rod" would stack a second hit + knockback).</li>
 *   <li>The knockback is 1.8 {@code EntityLivingBase#knockBack} applied with
 *       {@code setDeltaMovement} (motion / 2, -direction * 0.4, +0.4 Y capped), rebuilt
 *       from the velocity before the hit so the modern damage-event knockback and this
 *       one never stack.</li>
 *   <li>A 0-damage tag ({@code fishing_rod.damage: 0}) emulates 1.8
 *       {@code attackEntityFrom(0)}: ignored while the target is in the second half of
 *       its hurt window, otherwise it sets the 10-tick hurt animation, the hurt window
 *       and the same 0.4 knockback.</li>
 *   <li>{@code pullEntity} is skipped entirely for legacy owners: the 1.8 rod must not
 *       reel anything back (the old exit advice yanked the target twice).</li>
 *   <li>Hitbox: {@code ProjectileUtil#computeMargin} is forced to the full 0.3 for
 *       legacy-owned hooks (1.8 checked targets with a fixed {@code expand(0.3)}; the
 *       modern margin ramps from 0 to 0.3, so early casts missed).</li>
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
                )
                // 1.8 checked the rod's targets with a fixed expand(0.3); the modern
                // margin ramps from 0 to 0.3 over the first ticks, so early casts missed.
                .type(ElementMatchers.named(ProjectileUtil.class.getName()))
                .transform((builder, typeDescription, classLoader, javaModule, protectionDomain) -> builder
                        .visit(Advice.to(HitboxMarginSubAdvice.class)
                                .on(ElementMatchers.named("computeMargin")
                                        .and(ElementMatchers.takesArguments(Entity.class))))
                );
    }

    /** 1.8 rod hitbox: always use the full 0.3 entity margin for legacy-owned hooks. */
    public static class HitboxMarginSubAdvice {
        @Advice.OnMethodExit
        public static void onExit(@Advice.Argument(0) Entity source,
                                  @Advice.Return(readOnly = false) float margin) {
            if (!(source instanceof FishingHook)) {
                return;
            }
            Entity owner = ((FishingHook) source).getOwner();
            if (LegacyPlayerBridge.per_player) {
                if (!(owner instanceof Player)) {
                    return;
                }
                if (!LegacyPlayerBridge.isTarget(((Player) owner).getUUID())) {
                    return;
                }
            }
            margin = 0.3F;
        }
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

            // Rate limit per shooter: without it the rod can spam-tag the same victim
            // every cast (damage + knockback + a fresh hurt window) and looks like a
            // rod combo. Rejected hits still never attach the hook to players.
            if (owner instanceof Player
                    && !FishingRodBridge.allowHit(((Player) owner).getUUID(),
                    level.getGameTime())) {
                return target instanceof Player;
            }

            DamageSource source = hook.damageSources().thrown(hook, owner);
            double damage = FishingRodBridge.damage;
            // The exact 1.8 knockBack is rebuilt from the velocity before the hit, so the
            // modern damage event's own knockback never stacks on top of it.
            Vec3 before = living.getDeltaMovement();
            boolean tagged = false;
            if (damage > 0.0D && level instanceof ServerLevel) {
                // 1.8 gate: the rod tag only registers while the victim is NOT in the
                // second half of its hurt window. Right after a sword hit the rod does
                // nothing — no damage and no knockback.
                if ((float) living.damageCooldownTime
                        <= (float) living.invulnerableDuration / 2.0F) {
                    tagged = living.hurtServer((ServerLevel) level, source, (float) damage);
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
                    tagged = true;
                }
            }
            if (tagged) {
                // 1.8 EntityLivingBase#knockBack, applied through setDeltaMovement:
                //   motion /= 2; motion -= direction * 0.4; motionY += 0.4 (cap 0.4)
                // Calling knockback() would run the modern formula/event and, together
                // with hurtServer's own knockback, knock the victim twice.
                double dx = owner.getX() - living.getX();
                double dz = owner.getZ() - living.getZ();
                double length = Math.sqrt(dx * dx + dz * dz);
                if (length < 1.0E-4D) {
                    dx = (Math.random() - Math.random()) * 0.01D;
                    dz = (Math.random() - Math.random()) * 0.01D;
                    length = Math.max(1.0E-4D, Math.sqrt(dx * dx + dz * dz));
                }
                living.setDeltaMovement(new Vec3(
                        before.x / 2.0D - dx / length * 0.4D,
                        Math.min(0.4D, before.y / 2.0D + 0.4D),
                        before.z / 2.0D - dz / length * 0.4D));
                living.needsSync = true;
            }

            // PvP-server rod behaviour for players: damage/knockback only, but the hook
            // must NOT stick to the player and must NOT reel them back. Skipping the
            // original setHookedEntity keeps hookedIn == null, so pullEntity/retrieve
            // have nothing to pull. Other living entities keep the normal behaviour.
            return target instanceof Player;
        }
    }

    public static class PullEntitySubAdvice {
        /**
         * 1.8.8 rod: no reel pull-back at all. The low-version rod should only tag /
         * knock back, so the modern {@code pullEntity} is skipped entirely for legacy
         * owners (the earlier exit advice stacked an extra vertical term on top of it and
         * yanked the target twice).
         */
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        public static boolean onEnter(@Advice.This FishingHook hook) {
            Entity owner = hook.getOwner();
            if (LegacyPlayerBridge.per_player) {
                if (!(owner instanceof Player)) {
                    return false;
                }
                if (!LegacyPlayerBridge.isTarget(((Player) owner).getUUID())) {
                    return false;
                }
            }
            return true;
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
