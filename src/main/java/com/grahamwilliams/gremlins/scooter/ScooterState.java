package com.grahamwilliams.gremlins.scooter;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.StringRepresentable;

/**
 * The data attached to the one wolf that is Scooter. Its presence marks the entity as
 * Scooter; its fields carry the current chat trick, which clients read to draw the pose.
 *
 * @param trick     the trick in progress, {@link Trick#NONE} when idle
 * @param startTick the level game time the trick started at
 */
public record ScooterState(Trick trick, long startTick) {
    public static final ScooterState IDLE = new ScooterState(Trick.NONE, 0L);

    /** Lenient: an unknown or missing trick reads as NONE and a missing start as 0, so a bad save cannot lose the marker. */
    public static final Codec<ScooterState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Trick.CODEC.lenientOptionalFieldOf("trick", Trick.NONE).forGetter(ScooterState::trick),
            Codec.LONG.lenientOptionalFieldOf("start_tick", 0L).forGetter(ScooterState::startTick)
    ).apply(instance, ScooterState::new));

    public static final StreamCodec<ByteBuf, ScooterState> STREAM_CODEC = StreamCodec.composite(
            Trick.STREAM_CODEC, ScooterState::trick,
            ByteBufCodecs.VAR_LONG, ScooterState::startTick,
            ScooterState::new);

    /** Ticks since the trick started, at game time {@code now}. */
    public long elapsed(long now) {
        return now - startTick;
    }

    /** True while a timed trick that must not be interrupted is still playing. */
    public boolean isBusy(long now) {
        return trick.uninterruptible && elapsed(now) < trick.durationTicks;
    }

    /** True once a timed trick has run its course. */
    public boolean isFinished(long now) {
        return trick.durationTicks > 0 && elapsed(now) >= trick.durationTicks;
    }

    /**
     * Chat tricks. Durations are in ticks (from {@link ScooterPoseSpec}); 0 means "until
     * something ends it".
     */
    public enum Trick implements StringRepresentable {
        NONE("none", 0, false),
        /** Flops onto his back, holds, then rolls on round to his feet. */
        BANG_BANG("bang_bang", ScooterPoseSpec.ticks(ScooterPoseSpec.BANG_TOTAL_SECONDS), true),
        /** One full roll about the body's long axis. */
        ROLL_OVER("roll_over", ScooterPoseSpec.ticks(ScooterPoseSpec.ROLL_TOTAL_SECONDS), true),
        /** Lies flat until told "up"/"come"/"sit", given another trick, or his owner taps him. */
        LIE_DOWN("lie_down", 0, false),
        /** Rising after lying down. */
        GET_UP("get_up", ScooterPoseSpec.ticks(ScooterPoseSpec.LIE_RISE_SECONDS), false),
        /** A single bark; the state only lives long enough to be observed. */
        SPEAK("speak", ScooterPoseSpec.ticks(ScooterPoseSpec.SPEAK_SECONDS), false);

        public static final Codec<Trick> CODEC = StringRepresentable.fromEnum(Trick::values);
        /** Out-of-range ids decode as NONE rather than throwing. */
        public static final StreamCodec<ByteBuf, Trick> STREAM_CODEC = ByteBufCodecs.idMapper(
                ByIdMap.continuous(Trick::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO), Trick::ordinal);

        private final String name;
        public final int durationTicks;
        public final boolean uninterruptible;

        Trick(String name, int durationTicks, boolean uninterruptible) {
            this.name = name;
            this.durationTicks = durationTicks;
            this.uninterruptible = uninterruptible;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }
}
