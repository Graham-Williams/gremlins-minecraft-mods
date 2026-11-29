package com.grahamwilliams.gremlins.mixin;

import com.grahamwilliams.gremlins.scooter.Scooter;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Falling out of the world deals damage that bypasses invulnerability. Scooter is
 * rescued instead: moved to his owner (online, same dimension) or to the spawn point,
 * unhurt. {@code /kill} (generic kill) still kills him.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "onBelowWorld", at = @At("HEAD"), cancellable = true)
    private void gremlins$rescueScooter(CallbackInfo ci) {
        if ((Object) this instanceof Wolf wolf && Scooter.isScooter(wolf) && Scooter.rescueFromVoid(wolf)) {
            ci.cancel();
        }
    }
}
