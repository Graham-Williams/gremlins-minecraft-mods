package com.grahamwilliams.gremlins.scooter;

import com.grahamwilliams.gremlins.scooter.ScooterState.Trick;
import java.util.Comparator;
import java.util.EnumSet;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.jspecify.annotations.Nullable;

/**
 * Scooter chases rabbits ({@code #gremlins:scooter_chases}, minus tamed pets) as if he
 * can't stop. Whenever he is free and sees one within {@link #SPOT_RANGE}, he growls,
 * sprints after it, and once he has caught up he keeps darting round it and hopping
 * instead of stopping, barking all the while with a growl mixed in now and then. There
 * is no time limit: he keeps on while it stays within {@link #LOSE_RANGE} and his owner
 * within {@link #OWNER_RANGE}. When he loses it he rests {@link #COOLDOWN_TICKS}, then
 * goes again.
 *
 * <p>He never harms it: this goal only moves him and makes noise, and {@code MobMixin}
 * refuses him any target. Added to every wolf by the wolf mixin; inert unless the wolf
 * is Scooter. All sounds are played server-side, so every nearby player hears them.
 */
public class ScooterChaseGoal extends Goal {
    public static final double SPOT_RANGE = 12.0;
    /** Gives up when the rabbit gets this far away. */
    public static final double LOSE_RANGE = 16.0;
    /** Only chases while his owner is this close; vanilla follow and teleport bring him back. */
    public static final double OWNER_RANGE = 24.0;
    public static final double SPEED = 1.7;
    /** Within this distance he has caught up and starts darting round it. */
    public static final double CAUGHT_UP = 2.0;
    public static final double CIRCLE_RADIUS = 1.8;
    public static final int COOLDOWN_TICKS = 3 * 20;
    public static final int MAX_SIGHT_CHECKS = 3;
    /** A bark every 0.5 to 1.2 s... */
    public static final int BARK_MIN_TICKS = 10;
    public static final int BARK_MAX_TICKS = 24;
    /** ...with a growl in place of a bark every 3 to 5 s. */
    public static final int GROWL_MIN_TICKS = 60;
    public static final int GROWL_MAX_TICKS = 100;
    /** Chance per tick of an excited hop while he is darting round it. */
    public static final int HOP_ONE_IN = 8;

    private final Wolf wolf;
    private @Nullable LivingEntity quarry;
    private long cooldownUntil;
    private long nextSoundAt;
    private long nextGrowlAt;
    private float circleAngle;

    public ScooterChaseGoal(Wolf wolf) {
        this.wolf = wolf;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP));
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
                && wolf.distanceTo(quarry) < LOSE_RANGE
                && isFree();
    }

    @Override
    public void start() {
        long now = wolf.level().getGameTime();
        ScooterTricks.growl(wolf); // locked on
        nextSoundAt = now + between(BARK_MIN_TICKS, BARK_MAX_TICKS);
        nextGrowlAt = now + between(GROWL_MIN_TICKS, GROWL_MAX_TICKS);
        circleAngle = wolf.getRandom().nextFloat() * Mth.TWO_PI;
        wolf.getNavigation().moveTo(quarry, SPEED);
    }

    @Override
    public void tick() {
        long now = wolf.level().getGameTime();
        wolf.getLookControl().setLookAt(quarry, 30.0F, 30.0F);
        if (wolf.distanceTo(quarry) > CAUGHT_UP) {
            if (now % 5 == 0 || wolf.getNavigation().isDone()) {
                wolf.getNavigation().moveTo(quarry, SPEED);
            }
        } else {
            // Caught up: keep darting round it rather than stopping.
            if (now % 8 == 0 || wolf.getNavigation().isDone()) {
                circleAngle += 1.2F + wolf.getRandom().nextFloat();
                wolf.getNavigation().moveTo(
                        quarry.getX() + Mth.cos(circleAngle) * CIRCLE_RADIUS,
                        quarry.getY(),
                        quarry.getZ() + Mth.sin(circleAngle) * CIRCLE_RADIUS,
                        SPEED);
            }
            if (wolf.onGround() && wolf.getRandom().nextInt(HOP_ONE_IN) == 0) {
                wolf.getJumpControl().jump();
            }
        }
        if (now >= nextSoundAt) {
            if (now >= nextGrowlAt) {
                ScooterTricks.growl(wolf);
                nextGrowlAt = now + between(GROWL_MIN_TICKS, GROWL_MAX_TICKS);
            } else {
                ScooterTricks.bark(wolf);
            }
            nextSoundAt = now + between(BARK_MIN_TICKS, BARK_MAX_TICKS);
        }
    }

    private int between(int min, int max) {
        return min + wolf.getRandom().nextInt(max - min + 1);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        quarry = null;
        cooldownUntil = wolf.level().getGameTime() + COOLDOWN_TICKS;
        wolf.getNavigation().stop();
    }
}
