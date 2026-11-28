package com.grahamwilliams.gremlins.mixin;

import com.grahamwilliams.gremlins.scooter.Scooter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Scooter never harms anything. Every vanilla wolf target goal (owner hurt by, owner
 * hurt, hurt by, the untamed and skeleton targets) works by calling {@code setTarget},
 * and the melee and leap goals need a target, so refusing him any target neutralises
 * them all. {@code doHurtTarget} returning false without dealing damage is the backstop.
 */
@Mixin(Mob.class)
public abstract class MobMixin {
    @Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
    private void gremlins$scooterNeverTargets(LivingEntity target, CallbackInfo ci) {
        if (target != null && Scooter.isScooter((Mob) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "doHurtTarget", at = @At("HEAD"), cancellable = true)
    private void gremlins$scooterNeverBites(ServerLevel level, Entity target, CallbackInfoReturnable<Boolean> cir) {
        if (Scooter.isScooter((Mob) (Object) this)) {
            cir.setReturnValue(false);
        }
    }
}
