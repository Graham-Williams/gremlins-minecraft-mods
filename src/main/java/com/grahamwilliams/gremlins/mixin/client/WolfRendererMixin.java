package com.grahamwilliams.gremlins.mixin.client;

import com.grahamwilliams.gremlins.client.ScooterPose;
import com.grahamwilliams.gremlins.scooter.Scooter;
import com.grahamwilliams.gremlins.scooter.ScooterState;
import net.minecraft.client.renderer.entity.WolfRenderer;
import net.minecraft.client.renderer.entity.state.WolfRenderState;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Copies Scooter's synced trick and hat into his render state. */
@Mixin(WolfRenderer.class)
public abstract class WolfRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/animal/wolf/Wolf;Lnet/minecraft/client/renderer/entity/state/WolfRenderState;F)V",
            at = @At("TAIL"))
    private void gremlins$extractPetPose(Wolf wolf, WolfRenderState state, float partialTicks, CallbackInfo ci) {
        boolean scooter = Scooter.isScooter(wolf);
        state.setData(ScooterPose.IS_SCOOTER, scooter);
        state.setData(ScooterPose.HAT, scooter && Scooter.state(wolf).hat());
        if (!scooter) {
            state.setData(ScooterPose.KEY, ScooterPose.NONE);
            return;
        }
        ScooterState trick = Scooter.state(wolf);
        float elapsed = trick.elapsed(wolf.level().getGameTime()) + partialTicks;
        ScooterPose pose = new ScooterPose(trick.trick(), elapsed);
        state.setData(ScooterPose.KEY, pose);
        if (pose.suppressesSitting()) {
            state.isSitting = false;
        }
    }
}
