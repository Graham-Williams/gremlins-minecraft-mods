package com.grahamwilliams.gremlins.mixin;

import com.grahamwilliams.gremlins.scooter.Scooter;
import com.grahamwilliams.gremlins.scooter.ScooterChaseGoal;
import com.grahamwilliams.gremlins.scooter.ScooterTrickGoal;
import com.grahamwilliams.gremlins.scooter.ScooterTricks;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Scooter hooks on every wolf. Each one checks the Scooter marker first, so plain wolves
 * behave exactly as vanilla.
 */
@Mixin(Wolf.class)
public abstract class WolfMixin extends TamableAnimal {
    protected WolfMixin(EntityType<? extends TamableAnimal> type, Level level) {
        super(type, level);
    }

    /** Adds the trick freeze (top priority) and the chase (just above follow-owner). */
    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void gremlins$addScooterGoals(CallbackInfo ci) {
        Wolf self = (Wolf) (Object) this;
        this.goalSelector.addGoal(0, new ScooterTrickGoal(self));
        this.goalSelector.addGoal(5, new ScooterChaseGoal(self));
    }

    /** Ends finished tricks on the server. */
    @Inject(method = "tick", at = @At("TAIL"))
    private void gremlins$tickScooter(CallbackInfo ci) {
        Wolf self = (Wolf) (Object) this;
        if (!this.level().isClientSide() && Scooter.isScooter(self)) {
            ScooterTricks.tick(self);
        }
    }

    /** Scooter never mates, with either wolf as the one asking. */
    @Inject(method = "canMate", at = @At("HEAD"), cancellable = true)
    private void gremlins$scooterCannotMate(Animal partner, CallbackInfoReturnable<Boolean> cir) {
        if (Scooter.isScooter(this) || Scooter.isScooter(partner)) {
            cir.setReturnValue(false);
        }
    }
}
