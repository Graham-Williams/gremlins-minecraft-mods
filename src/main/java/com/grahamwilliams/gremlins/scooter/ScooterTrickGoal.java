package com.grahamwilliams.gremlins.scooter;

import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.wolf.Wolf;

/**
 * Holds Scooter still while a flop or roll plays: takes the move and look flags at top
 * priority, so following, wandering, begging and chasing all pause. It leaves the jump
 * flag free so vanilla's float goal still keeps him afloat in water. Added to every wolf
 * by the wolf mixin; inert unless the wolf is Scooter.
 */
public class ScooterTrickGoal extends Goal {
    private final Wolf wolf;

    public ScooterTrickGoal(Wolf wolf) {
        this.wolf = wolf;
        // Not JUMP: FloatGoal needs it to keep him afloat in water.
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return Scooter.isScooter(wolf) && Scooter.state(wolf).isBusy(wolf.level().getGameTime());
    }

    @Override
    public void start() {
        wolf.getNavigation().stop();
    }

    @Override
    public void tick() {
        wolf.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }
}
