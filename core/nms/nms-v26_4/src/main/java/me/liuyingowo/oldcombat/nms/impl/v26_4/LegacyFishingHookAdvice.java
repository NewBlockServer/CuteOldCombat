package me.liuyingowo.oldcombat.nms.impl.v26_4;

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

            if (owner instanceof Player
                    && !FishingRodBridge.allowHit(((Player) owner).getUUID(),
                    level.getGameTime())) {
                return target instanceof Player;
            }

            DamageSource source = hook.damageSources().thrown(hook, owner);
            double damage = FishingRodBridge.damage;
            Vec3 before = living.getDeltaMovement();
            boolean tagged = false;
            if (damage > 0.0D && level instanceof ServerLevel) {
                if ((float) living.damageCooldownTime
                        <= (float) living.invulnerableDuration / 2.0F) {
                    tagged = living.hurtServer((ServerLevel) level, source, (float) damage);
                }
            } else if (damage <= 0.0D) {
                if ((float) living.damageCooldownTime
                        <= (float) living.invulnerableDuration / 2.0F) {
                    living.lastHurt = 0.0F;
                    living.damageCooldownTime = living.invulnerableDuration;
                    living.hurtTime = living.hurtDuration = 10;
                    tagged = true;
                }
            }
            if (tagged) {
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

            return target instanceof Player;
        }
    }

    public static class PullEntitySubAdvice {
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
            returnValue = 3;
        }
    }
}
