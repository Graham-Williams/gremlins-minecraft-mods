package com.grahamwilliams.gremlins.mixin;

import com.grahamwilliams.gremlins.scooter.Scooter;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Scooter is a puppy for good: his age lock cannot be removed (the golden dandelion
 * does nothing to him) and nothing can set his age to adult, whether growth ticks,
 * feeding or a direct {@code setAge}.
 */
@Mixin(AgeableMob.class)
public abstract class AgeableMobMixin {
    @Inject(method = "canUseGoldenDandelion", at = @At("HEAD"), cancellable = true)
    private static void gremlins$dandelionIgnoresScooter(
            ItemStack itemInHand, boolean isBaby, int cooldown, Mob mob, CallbackInfoReturnable<Boolean> cir) {
        if (Scooter.isScooter(mob)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "setAgeLocked(Z)V", at = @At("HEAD"), cancellable = true)
    private void gremlins$scooterStaysAgeLocked(boolean locked, CallbackInfo ci) {
        if (!locked && Scooter.isScooter((AgeableMob) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "setAge", at = @At("HEAD"), cancellable = true)
    private void gremlins$scooterNeverGrowsUp(int newAge, CallbackInfo ci) {
        if (newAge >= 0 && Scooter.isScooter((AgeableMob) (Object) this)) {
            ci.cancel();
        }
    }
}
