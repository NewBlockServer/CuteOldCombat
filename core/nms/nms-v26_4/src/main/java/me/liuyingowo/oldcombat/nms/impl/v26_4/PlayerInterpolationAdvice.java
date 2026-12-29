package me.liuyingowo.oldcombat.nms.impl.v26_4;

import me.liuyingowo.oldcombat.nms.adapter.AgentPatch;
import me.liuyingowo.oldcombat.nms.bridge.InterpolationBridge;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.matcher.ElementMatchers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PositionPath;
import net.minecraft.world.entity.SteppedInterpolationTracker;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * 26.4 服务端玩家位置包修复（MC-311974 / MC-311976）：
 * <p>受 {@link InterpolationBridge} 开关与按玩家 1.8.8 判定控制（默认关闭），
 * 避免影响现代 PvP（合金POT/钻石套/水晶等）的原版 26.4 分步插值同步。
 */
public final class PlayerInterpolationAdvice {

    private PlayerInterpolationAdvice() {
    }

    public static AgentPatch patch() {
        return (agentBuilder, logger) -> {
            logger.info("Player interpolation smoothing hook installed!");
            return agentBuilder
                    .type(ElementMatchers.named(SteppedInterpolationTracker.class.getName()))
                    .transform((builder, typeDescription, classLoader, javaModule, protectionDomain) ->
                            builder.visit(Advice.to(PlayerInterpolationAdvice.class)
                                    .on(ElementMatchers.named("getPositionPath")
                                            .and(ElementMatchers.takesArguments(Vec3.class)))));
        };
    }

    @Advice.OnMethodExit
    public static void onExit(@Advice.FieldValue("entity") Entity entity,
                              @Advice.Argument(0) Vec3 currentPosition,
                              @Advice.Return(readOnly = false) PositionPath result) {
        if (entity instanceof Player player
                && result instanceof PositionPath.Stepped
                && InterpolationBridge.shouldFlatten(player.getUUID())) {
            result = PositionPath.of(currentPosition);
        }
    }
}
