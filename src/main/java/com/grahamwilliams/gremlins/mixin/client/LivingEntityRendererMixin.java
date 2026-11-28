package com.grahamwilliams.gremlins.mixin.client;

import com.grahamwilliams.gremlins.client.ScooterPose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies Scooter's trick pose after vanilla's body rotation. */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @Inject(method = "setupRotations", at = @At("TAIL"))
    private void gremlins$applyScooterPose(
            LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float entityScale, CallbackInfo ci) {
        ScooterPose pose = state.getData(ScooterPose.KEY);
        if (pose != null && pose != ScooterPose.NONE && state.deathTime <= 0.0F) {
            pose.apply(poseStack);
        }
    }
}
