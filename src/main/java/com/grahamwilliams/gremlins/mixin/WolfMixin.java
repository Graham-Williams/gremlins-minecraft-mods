package com.grahamwilliams.gremlins.mixin;

import com.grahamwilliams.gremlins.scooter.Scooter;
import com.grahamwilliams.gremlins.scooter.ScooterCall;
import com.grahamwilliams.gremlins.scooter.ScooterChaseGoal;
import com.grahamwilliams.gremlins.scooter.ScooterComeGoal;
import com.grahamwilliams.gremlins.scooter.ScooterRecord;
import com.grahamwilliams.gremlins.scooter.ScooterTrickGoal;
import com.grahamwilliams.gremlins.scooter.ScooterTricks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.player.Player;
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

    /**
     * Adds the trick freeze (top priority), the run to a caller (above sitting) and the
     * chase (just above follow-owner).
     */
    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void gremlins$addPetGoals(CallbackInfo ci) {
        Wolf self = (Wolf) (Object) this;
        this.goalSelector.addGoal(0, new ScooterTrickGoal(self));
        this.goalSelector.addGoal(1, new ScooterComeGoal(self));
        this.goalSelector.addGoal(5, new ScooterChaseGoal(self));
    }

    /** On the server: ends finished tricks and runs, and keeps the record's position current. */
    @Inject(method = "tick", at = @At("TAIL"))
    private void gremlins$tickPet(CallbackInfo ci) {
        Wolf self = (Wolf) (Object) this;
        if (this.level() instanceof ServerLevel level && Scooter.isScooter(self)) {
            ScooterTricks.tick(self);
            ScooterCall.tick(self);
            if (this.tickCount % Scooter.RECORD_REFRESH_TICKS == 0) {
                ScooterRecord.get(level.getServer()).seen(self);
            }
        }
    }

    /**
     * A bag of treats held out to Scooter is for shaking: the click passes through him to
     * the bag, which rattles and gives him his treat. Otherwise his owner's click would
     * sit or stand him (vanilla) and the bag would never be used. Both sides, so the
     * client goes on to use the bag too.
     *
     * <p>With the bag in the main hand the off hand's click passes as well. A use that
     * passes makes the game try the click again with the other hand, and the bag's use
     * passes while it is on cooldown: a second click, or a held button, would otherwise
     * reach vanilla through the off hand and sit or stand him, or dye his collar with
     * what that hand holds. With the bag in the off hand the main hand still goes first,
     * as it does over any off-hand item: his owner's click is vanilla's.
     */
    @Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
    private void gremlins$treatsPassThroughPet(Player player, InteractionHand hand,
                                               CallbackInfoReturnable<InteractionResult> cir) {
        if (Scooter.isScooter(this)
                && (player.getItemInHand(hand).is(Scooter.TREATS) || player.getMainHandItem().is(Scooter.TREATS))) {
            cir.setReturnValue(InteractionResult.PASS);
        }
    }

    /** Scooter never gets angry: no anger timer... */
    @Inject(method = "setPersistentAngerEndTime", at = @At("HEAD"), cancellable = true)
    private void gremlins$petNeverAngry(long endTime, CallbackInfo ci) {
        if (endTime > 0 && Scooter.isScooter(this)) {
            ci.cancel();
        }
    }

    /** ...and no one to be angry at. */
    @Inject(method = "setPersistentAngerTarget", at = @At("HEAD"), cancellable = true)
    private void gremlins$petHasNoAngerTarget(EntityReference<LivingEntity> target, CallbackInfo ci) {
        if (target != null && Scooter.isScooter(this)) {
            ci.cancel();
        }
    }

    /** No offspring with Scooter as either parent (covers a spawn egg used on him). */
    @Inject(method = "getBreedOffspring", at = @At("HEAD"), cancellable = true)
    private void gremlins$petHasNoOffspring(ServerLevel level, AgeableMob partner, CallbackInfoReturnable<Wolf> cir) {
        if (Scooter.isScooter(this) || Scooter.isScooter(partner)) {
            cir.setReturnValue(null);
        }
    }

    /**
     * Only his owner may leash him: a lead in anyone else's hand does nothing, so nobody
     * can drag him off (or into the void). Moving a lead his owner holds onto a fence
     * knot or another mob is still allowed.
     */
    @Override
    public boolean canHaveALeashAttachedTo(Entity entity) {
        if (Scooter.isScooter(this)) {
            EntityReference<LivingEntity> owner = this.getOwnerReference();
            boolean isOwner = owner != null && owner.getUUID().equals(entity.getUUID());
            boolean ownerIsHolding = owner != null && this.getLeashHolder() != null
                    && owner.getUUID().equals(this.getLeashHolder().getUUID());
            if (!isOwner && !ownerIsHolding) {
                return false;
            }
        }
        return super.canHaveALeashAttachedTo(entity);
    }

    /** Scooter never mates, with either wolf as the one asking. */
    @Inject(method = "canMate", at = @At("HEAD"), cancellable = true)
    private void gremlins$petCannotMate(Animal partner, CallbackInfoReturnable<Boolean> cir) {
        if (Scooter.isScooter(this) || Scooter.isScooter(partner)) {
            cir.setReturnValue(false);
        }
    }
}
