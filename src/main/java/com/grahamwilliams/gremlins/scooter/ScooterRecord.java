package com.grahamwilliams.gremlins.scooter;

import com.grahamwilliams.gremlins.Gremlins;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * World-level record of the one Scooter, kept in the overworld's saved data
 * ({@code data/gremlins/scooter.dat}). Once he is summoned it holds his UUID, which is
 * what stops a second collar or a second give. {@code /gremlins scooter reset} clears it.
 */
public final class ScooterRecord extends SavedData {
    private static final Codec<ScooterRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.optionalFieldOf("scooter").forGetter(record -> record.scooter)
    ).apply(instance, ScooterRecord::new));

    // A null DataFixTypes is allowed: Fabric API skips data fixing for it.
    public static final SavedDataType<ScooterRecord> TYPE =
            new SavedDataType<>(Gremlins.id("scooter"), ScooterRecord::new, CODEC, null);

    private Optional<UUID> scooter;

    private ScooterRecord() {
        this(Optional.empty());
    }

    private ScooterRecord(Optional<UUID> scooter) {
        this.scooter = scooter;
    }

    public static ScooterRecord get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public Optional<UUID> scooter() {
        return scooter;
    }

    public boolean exists() {
        return scooter.isPresent();
    }

    public void set(UUID uuid) {
        scooter = Optional.of(uuid);
        setDirty();
    }

    public void clear() {
        scooter = Optional.empty();
        setDirty();
    }
}
