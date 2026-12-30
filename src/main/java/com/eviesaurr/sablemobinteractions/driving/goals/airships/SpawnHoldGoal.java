package com.eviesaurr.sablemobinteractions.driving.goals.airships;

import com.eviesaurr.sablemobinteractions.driving.DriveCommand;
import com.eviesaurr.sablemobinteractions.driving.DriveContext;
import com.eviesaurr.sablemobinteractions.driving.DriveGoal;
import com.eviesaurr.sablemobinteractions.driving.DriveGoalType;
import com.eviesaurr.sablemobinteractions.driving.DriveGoals;
import com.eviesaurr.sablemobinteractions.worldgen.vehicle.VehicleSpawnHold;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

public record SpawnHoldGoal(int ticks) implements DriveGoal {

    public static final MapCodec<SpawnHoldGoal> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.INT.optionalFieldOf("ticks", 140).forGetter(SpawnHoldGoal::ticks)
    ).apply(instance, SpawnHoldGoal::new));

    public static SpawnHoldGoal defaults() {
        return new SpawnHoldGoal(140);
    }

    @Override
    public DriveGoalType<?> type() {
        return DriveGoals.SPAWN_HOLD;
    }

    @Override
    public void apply(DriveContext context, DriveCommand command) {
        if (VehicleSpawnHold.isHeld(context.subLevel().getUniqueId())) {
            command.override = true;
            command.throttle = 0.0;
            command.note = "holding at spawn";
        }
    }
}