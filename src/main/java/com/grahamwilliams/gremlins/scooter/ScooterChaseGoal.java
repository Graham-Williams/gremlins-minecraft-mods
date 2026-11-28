package com.grahamwilliams.gremlins.scooter;

import com.grahamwilliams.gremlins.scooter.ScooterState.Trick;
import java.util.Comparator;
import java.util.EnumSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.jspecify.annotations.Nullable;

/**
 * Scooter chases small animals ({@code #gremlins:scooter_chases}, minus tamed pets) for
 * fun: he growls once and sprints after one he can see, barking now and then, gives up after a while or
 * when it gets away, then trots back to his owner and rests before the next chase. He
 * never attacks: the goal only moves him, it never sets a target.
 *
 * <p>Added to every wolf by the wolf mixin; inert unless the wolf is Scooter.
 */
public class ScooterChaseGoal extends Goal {
    public static final double SPOT_RANGE = 12.0;
    public static final double OWNER_RANGE = 20.0;
    public static final double GIVE_UP_RANGE = 20.0;
    public static final double SPEED = 1.5;
    public static final int MAX_CHASE_TICKS = 8 * 20;
    public static final int COOLDOWN_TICKS = 15 * 20;
    public static final int MAX_SIGHT_CHECKS = 3;

    private final Wolf wolf;
    private @Nullable LivingEntity quarry;
    private int chaseTicks;
    private long cooldownUntil;

    public ScooterChaseGoal(Wolf wolf) {
        this.wolf = wolf;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    /** True for an animal Scooter would chase. */
    public static boolean isQuarry(LivingEntity entity) {
        return entity.is(Scooter.CHASES)
                && entity.isAlive()
                && !(entity instanceof TamableAnimal pet && pet.isTame());
    }

    private boolean isFree() {
        if (!Scooter.isScooter(wolf) || wolf.isOrderedToSit() || wolf.isInSittingPose() || wolf.isPassenger()
                || wolf.isLeashed() || wolf.getTarget() != null) {
            return false;
        }
        Trick trick = Scooter.state(wolf).trick();
        if (trick != Trick.NONE && trick != Trick.SPEAK) {
            return false;
        }
        LivingEntity owner = wolf.getOwner();
        return owner != null && owner.level() == wolf.level() && wolf.distanceTo(owner) <= OWNER_RANGE;
    }

    @Override
    public boolean canUse() {
        // Look around only every few ticks, as vanilla target goals do.
        if (wolf.getRandom().nextInt(reducedTickDelay(10)) != 0) {
            return false;
        }
        return canStart();
    }

    /**
     * {@link #canUse()} without the random throttle: true, with the quarry chosen, if he
     * is free, rested, and can see quarry in range. Only the nearest
     * {@link #MAX_SIGHT_CHECKS} candidates are ray-cast.
     */
    public boolean canStart() {
        if (wolf.level().getGameTime() < cooldownUntil || !isFree()) {
            return false;
        }
        quarry = wolf.level()
                .getEntitiesOfClass(LivingEntity.class, wolf.getBoundingBox().inflate(SPOT_RANGE),
                        entity -> isQuarry(entity) && wolf.distanceTo(entity) <= SPOT_RANGE)
                .stream()
                .sorted(Comparator.comparingDouble(wolf::distanceToSqr))
                .limit(MAX_SIGHT_CHECKS)
                .filter(wolf::hasLineOfSight)
                .findFirst()
                .orElse(null);
        return quarry != null;
    }

    @Override
    public boolean canContinueToUse() {
        return quarry != null
                && isQuarry(quarry)
                && quarry.level() == wolf.level()
                && chaseTicks < MAX_CHASE_TICKS
                && wolf.distanceTo(quarry) < GIVE_UP_RANGE
                && isFree();
    }

    @Override
    public void start() {
        chaseTicks = 0;
        ScooterTricks.growl(wolf);
        wolf.getNavigation().moveTo(quarry, SPEED);
    }

    @Override
    public void tick() {
        chaseTicks++;
        wolf.getLookControl().setLookAt(quarry, 30.0F, 30.0F);
        if (chaseTicks % 10 == 0) {
            wolf.getNavigation().moveTo(quarry, SPEED);
        }
        if (wolf.getRandom().nextInt(40) == 0) {
            ScooterTricks.bark(wolf);
        }
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        quarry = null;
        cooldownUntil = wolf.level().getGameTime() + COOLDOWN_TICKS;
        LivingEntity owner = wolf.getOwner();
        if (owner != null && owner.level() == wolf.level() && !wolf.isOrderedToSit()) {
            wolf.getNavigation().moveTo(owner, 1.0); // trot back
        } else {
            wolf.getNavigation().stop();
        }
    }
}
