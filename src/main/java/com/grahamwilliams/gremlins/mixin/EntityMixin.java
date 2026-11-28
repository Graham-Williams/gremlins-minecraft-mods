package com.grahamwilliams.gremlins.mixin;

import com.grahamwilliams.gremlins.scooter.Scooter;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla lets creative-mode players hurt invulnerable entities. Scooter is immune to
 * them too: only damage that bypasses invulnerability ({@code /kill}, the void) can
 * hurt him.
 */
@Mixin(Entity.class)
public abstract class EntityMixin {
    @Inject(method = "isInvulnerableToBase", at = @At("HEAD"), cancellable = true)
    private void gremlins$scooterIgnoresCreativePlayers(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        if (Scooter.isScooter((Entity) (Object) this) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            cir.setReturnValue(true);
        }
    }
}
