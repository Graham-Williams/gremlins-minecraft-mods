package com.grahamwilliams.gremlins.mixin;

import net.minecraft.world.entity.AgeableMob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Exposes {@code AgeableMob#setAgeLocked}, which is protected. */
@Mixin(AgeableMob.class)
public interface AgeableMobAccessor {
    @Invoker("setAgeLocked")
    void gremlins$setAgeLocked(boolean locked);
}
