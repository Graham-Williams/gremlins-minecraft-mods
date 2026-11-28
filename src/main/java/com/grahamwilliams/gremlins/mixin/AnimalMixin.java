package com.grahamwilliams.gremlins.mixin;

import com.grahamwilliams.gremlins.scooter.Scooter;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Scooter never enters love mode, so he can never breed and no puppy can inherit his
 * variant. Feeding him still heals him (that path does not go through love mode).
 */
@Mixin(Animal.class)
public abstract class AnimalMixin {
    @Inject(method = "canFallInLove", at = @At("HEAD"), cancellable = true)
    private void gremlins$scooterCannotFallInLove(CallbackInfoReturnable<Boolean> cir) {
        if (Scooter.isScooter((Animal) (Object) this)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "setInLove", at = @At("HEAD"), cancellable = true)
    private void gremlins$scooterNeverInLove(Player player, CallbackInfo ci) {
        if (Scooter.isScooter((Animal) (Object) this)) {
            ci.cancel();
        }
    }
}
