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
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;

public record MaintainAltitudeGoal(double clearance, double minAltitude, double maxAltitude, double lookahead,
                                   double tolerance, double climbRate, double leverHover, double leverGain,
                                   double leverDamping) implements DriveGoal {

    public static final MapCodec<MaintainAltitudeGoal> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.DOUBLE.optionalFieldOf("clearance", 40.0).forGetter(MaintainAltitudeGoal::clearance),
            Codec.DOUBLE.optionalFieldOf("min_altitude", 0.0).forGetter(MaintainAltitudeGoal::minAltitude),
            Codec.DOUBLE.optionalFieldOf("max_altitude", 0.0).forGetter(MaintainAltitudeGoal::maxAltitude),
            Codec.DOUBLE.optionalFieldOf("lookahead", 48.0).forGetter(MaintainAltitudeGoal::lookahead),
            Codec.DOUBLE.optionalFieldOf("tolerance", 3.0).forGetter(MaintainAltitudeGoal::tolerance),
            Codec.DOUBLE.optionalFieldOf("climb_rate", 4.0).forGetter(MaintainAltitudeGoal::climbRate),
            Codec.DOUBLE.optionalFieldOf("lever_hover", -1.0).forGetter(MaintainAltitudeGoal::leverHover),
            Codec.DOUBLE.optionalFieldOf("lever_gain", 0.2).forGetter(MaintainAltitudeGoal::leverGain),
            Codec.DOUBLE.optionalFieldOf("lever_damping", 1.0).forGetter(MaintainAltitudeGoal::leverDamping)
    ).apply(instance, MaintainAltitudeGoal::new));

    public static MaintainAltitudeGoal defaults() {
        return new MaintainAltitudeGoal(40.0, 0.0, 0.0, 48.0, 3.0, 4.0, -1.0, 0.2, 1.0);
    }

    @Override
    public DriveGoalType<?> type() {
        return DriveGoals.MAINTAIN_ALTITUDE;
    }

    @Override
    public void apply(DriveContext context, DriveCommand command) {
        if (VehicleSpawnHold.isHeld(context.subLevel().getUniqueId())) {
            return;
        }
        ServerLevel level = context.level();
        double x = context.carPos().x;
        double z = context.carPos().z;
        double ground = Double.NEGATIVE_INFINITY;
        for (int i = 0; i <= 3; i++) {
            double reach = lookahead * i / 3.0;
            double sx = x + context.headingX() * reach;
            double sz = z + context.headingZ() * reach;
            BlockPos column = BlockPos.containing(sx, 0, sz);
            if (!level.hasChunkAt(column)) {
                continue;
            }
            ground = Math.max(ground, level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ()));
        }
        if (ground == Double.NEGATIVE_INFINITY) {
            ground = context.carPos().y - clearance;
        }
        double target = Math.max(ground + clearance, minAltitude);
        double ceiling = level.getMaxBuildHeight() - 8;
        if (maxAltitude > 0) {
            ceiling = Math.min(ceiling, maxAltitude);
        }
        target = Mth.clamp(target, level.getMinBuildHeight() + 8, ceiling);
        command.setAltitude(target, tolerance, climbRate);
        if (leverHover >= 0) {
            command.setAltitudeLever(leverHover, leverGain, leverDamping);
        }
    }
}