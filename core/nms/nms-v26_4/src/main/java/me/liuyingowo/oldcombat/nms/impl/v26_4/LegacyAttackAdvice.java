package me.liuyingowo.oldcombat.nms.impl.v26_4;

import me.liuyingowo.oldcombat.nms.adapter.AgentPatch;
import me.liuyingowo.oldcombat.nms.bridge.LegacyCombatBridge;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.matcher.ElementMatchers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public class LegacyAttackAdvice {

    private LegacyAttackAdvice() {
    }

    public static AgentPatch patch() {
        return (agentBuilder, logger) -> agentBuilder
                .type(ElementMatchers.named(net.minecraft.world.entity.player.Player.class.getName()))
                .transform((builder, typeDescription, classLoader, javaModule, protectionDomain) ->
                        builder
                                .visit(Advice.to(SweepSubAdvice.class)
                                        .on(ElementMatchers.named("isSweepAttack")
                                                .and(ElementMatchers.takesArguments(
                                                        boolean.class,
                                                        boolean.class,
                                                        boolean.class
                                                ))
                                        )
                                )
                                // 26.4.1 changed Player#canCriticalAttack(Entity) from private to public;
                                // match by name + parameter without restricting visibility.
                                .visit(Advice.to(CriticalSubAdvice.class)
                                        .on(ElementMatchers.named("canCriticalAttack")
                                                .and(ElementMatchers.takesArguments(Entity.class)))
                                )
                );
    }

    public static class CriticalSubAdvice {
        @Advice.OnMethodExit
        public static void onExit(@Advice.This Player attacker,
                                  @Advice.Argument(0) Entity target,
                                  @Advice.Return(readOnly = false) boolean returnValue) {
            if (returnValue || attacker == null
                    || !LegacyCombatBridge.sprintCriticals(attacker.getUUID())) {
                return;
            }
            if (attacker.fallDistance > 0.0f
                    && !attacker.onGround()
                    && !attacker.onClimbable()
                    && !attacker.isInWater()
                    && !attacker.isMobilityRestricted()
                    && !attacker.isPassenger()
                    && target instanceof LivingEntity) {
                returnValue = true;
            }
        }
    }

    public static class SweepSubAdvice {
        @Advice.OnMethodExit
        public static void onExit(@Advice.This Player attacker,
                                  @Advice.Return(readOnly = false) boolean returnValue) {
            if (attacker == null || !LegacyCombatBridge.sweepDisabled(attacker.getUUID())) {
                return;
            }
            returnValue = false;
        }
    }
}
