package com.eviesaurr.sablemobinteractions.driving.goals.airships;

import com.eviesaurr.sablemobinteractions.driving.DriveCommand;
import com.eviesaurr.sablemobinteractions.driving.DriveContext;
import com.eviesaurr.sablemobinteractions.driving.DriveGoal;
import com.eviesaurr.sablemobinteractions.driving.DriveGoalType;
import com.eviesaurr.sablemobinteractions.driving.DriveGoals;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

public record SearchingGoal(double legLength, double spacing, int rows, double arriveDistance,
                            double turnRadius) implements DriveGoal {

    public static final MapCodec<SearchingGoal> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.DOUBLE.optionalFieldOf("leg_length", 384.0).forGetter(SearchingGoal::legLength),
            Codec.DOUBLE.optionalFieldOf("spacing", 96.0).forGetter(SearchingGoal::spacing),
            Codec.intRange(1, 64).optionalFieldOf("rows", 9).forGetter(SearchingGoal::rows),
            Codec.DOUBLE.optionalFieldOf("arrive_distance", 48.0).forGetter(SearchingGoal::arriveDistance),
            Codec.DOUBLE.optionalFieldOf("turn_radius", 64.0).forGetter(SearchingGoal::turnRadius)
    ).apply(instance, SearchingGoal::new));

    private static final String CENTER_X = "SmiSearchX";
    private static final String CENTER_Z = "SmiSearchZ";

    private static final class State {
        Vec3 center;
        boolean swap;
        int index = -1;
    }

    public static SearchingGoal defaults() {
        return new SearchingGoal(384.0, 96.0, 9, 48.0, 64.0);
    }

    @Override
    public DriveGoalType<?> type() {
        return DriveGoals.SEARCH_GRID;
    }

    @Override
    public void apply(DriveContext context, DriveCommand command) {
        Vec3 car = context.carPos();
        if (Math.abs(car.x) > 1.0E6 || Math.abs(car.z) > 1.0E6) {
            return;
        }
        State state = context.state(this, State::new);
        if (state.center == null) {
            CompoundTag data = context.pilot().getPersistentData();
            if (data.contains(CENTER_X)) {
                state.center = new Vec3(data.getDouble(CENTER_X), car.y, data.getDouble(CENTER_Z));
            } else {
                state.center = car;
                data.putDouble(CENTER_X, car.x);
                data.putDouble(CENTER_Z, car.z);
            }
            state.swap = (context.pilot().getUUID().hashCode() & 1) == 1;
        }
        if (command.hasHeading || command.override) {
            return;
        }

        double reach = Math.max(arriveDistance, Math.max(turnRadius, context.halfLength()));
        double gap = Math.max(spacing, turnRadius * 2.0);
        int count = rows * 2;
        double extent = legLength + gap * rows;

        if (state.index < 0) {
            state.index = nearest(state, car, count, gap);
        }
        Vec3 waypoint = waypoint(state, state.index, gap);
        double dx = waypoint.x - car.x;
        double dz = waypoint.z - car.z;
        double distance = Math.hypot(dx, dz);

        if (distance > extent) {
            state.index = nearest(state, car, count, gap);
            waypoint = waypoint(state, state.index, gap);
        } else {
            boolean passed = distance < reach * 3.0 && dx * context.headingX() + dz * context.headingZ() < 0;
            if (distance < reach || passed) {
                state.index = (state.index + 1) % count;
                waypoint = waypoint(state, state.index, gap);
            }
        }
        command.setHeading(Math.atan2(waypoint.z - car.z, waypoint.x - car.x), "searching for a player");
    }

    private int nearest(State state, Vec3 car, int count, double gap) {
        int best = 0;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            Vec3 point = waypoint(state, i, gap);
            double distance = Math.hypot(point.x - car.x, point.z - car.z);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = i;
            }
        }
        return best;
    }

    private Vec3 waypoint(State state, int index, double gap) {
        int row = index / 2;
        boolean far = (index % 2 == 0) == (row % 2 == 0);
        double along = (far ? 1 : -1) * legLength / 2.0;
        double across = (row - (rows - 1) / 2.0) * gap;
        double x = state.swap ? across : along;
        double z = state.swap ? along : across;
        return new Vec3(state.center.x + x, state.center.y, state.center.z + z);
    }
}