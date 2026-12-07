package com.grahamwilliams.gremlins.client;

import com.grahamwilliams.gremlins.scooter.ScooterPoseSpec;
import com.grahamwilliams.gremlins.scooter.ScooterState.Trick;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;

/**
 * Client-side trick pose for Scooter, extracted into his render state and applied to the
 * pose stack in {@code setupRotations}. Pose-stack transforms are applied before the
 * model is drawn, so they stack on top of whatever model animation a resource pack
 * (for example an EMF wolf model) runs, the same way vanilla's death tip-over does.
 * All numbers live in {@link ScooterPoseSpec}.
 *
 * @param trick   the synced trick
 * @param elapsed ticks since it started, including the partial tick
 */
public record ScooterPose(Trick trick, float elapsed) {
    public static final ScooterPose NONE = new ScooterPose(Trick.NONE, 0.0F);

    public static final RenderStateDataKey<ScooterPose> KEY = RenderStateDataKey.create(() -> "gremlins:pet_pose");

    /** Whether the wolf being drawn is Scooter (set for every wolf, so a reused state is never stale). */
    public static final RenderStateDataKey<Boolean> IS_SCOOTER = RenderStateDataKey.create(() -> "gremlins:is_pet");

    /** Whether the wolf being drawn wears the hat (set for every wolf, like {@link #IS_SCOOTER}). */
    public static final RenderStateDataKey<Boolean> HAT = RenderStateDataKey.create(() -> "gremlins:pet_hat");

    private static final float PX = 1.0F / 16.0F;

    /** True while the model must be in its standing pose even if he is ordered to sit. */
    public boolean suppressesSitting() {
        return trick == Trick.BANG_BANG || trick == Trick.ROLL_OVER
                || trick == Trick.LIE_DOWN || trick == Trick.GET_UP;
    }

    private float seconds() {
        return elapsed / 20.0F;
    }

    /** Roll angle (degrees) right now; 0 for tricks that do not roll. */
    public float theta() {
        return switch (trick) {
            case BANG_BANG -> ScooterPoseSpec.bangTheta(seconds());
            case ROLL_OVER -> ScooterPoseSpec.rollTheta(seconds());
            default -> 0.0F;
        };
    }

    /**
     * Applies the pose. Called after vanilla has turned the stack to his body yaw and
     * scaled it by his entity scale, so model pixels scale with him.
     */
    public void apply(PoseStack poseStack) {
        switch (trick) {
            case BANG_BANG, ROLL_OVER -> {
                float theta = theta();
                float dy = ScooterPoseSpec.rollDy(theta);
                poseStack.translate(0.0F, (ScooterPoseSpec.PIVOT_PX + dy) * PX, 0.0F);
                poseStack.rotateDegrees(Axis.ZP, theta);
                poseStack.translate(0.0F, -ScooterPoseSpec.PIVOT_PX * PX, 0.0F);
            }
            case LIE_DOWN -> poseStack.translate(0.0F, ScooterPoseSpec.lieDy(seconds()) * PX, 0.0F);
            case GET_UP -> poseStack.translate(0.0F, ScooterPoseSpec.riseDy(seconds()) * PX, 0.0F);
            default -> {
            }
        }
    }
}
