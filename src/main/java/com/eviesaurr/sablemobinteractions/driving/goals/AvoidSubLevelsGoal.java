package com.eviesaurr.sablemobinteractions.driving.goals;

import com.eviesaurr.sablemobinteractions.driving.DriveCommand;
import com.eviesaurr.sablemobinteractions.driving.DriveContext;
import com.eviesaurr.sablemobinteractions.driving.DriveGoal;
import com.eviesaurr.sablemobinteractions.driving.DriveGoalType;
import com.eviesaurr.sablemobinteractions.driving.DriveGoals;
import com.eviesaurr.sablemobinteractions.worldgen.vehicle.VehicleSpawnHold;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public record AvoidSubLevelsGoal(double scanRange, int horizonTicks, double margin, double minTurnDegrees,
                                 double maxTurnDegrees, double climbStep) implements DriveGoal {

    public static final MapCodec<AvoidSubLevelsGoal> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.DOUBLE.optionalFieldOf("scan_range", 192.0).forGetter(AvoidSubLevelsGoal::scanRange),
            Codec.INT.optionalFieldOf("horizon_ticks", 300).forGetter(AvoidSubLevelsGoal::horizonTicks),
            Codec.DOUBLE.optionalFieldOf("margin", 12.0).forGetter(AvoidSubLevelsGoal::margin),
            Codec.DOUBLE.optionalFieldOf("min_turn_degrees", 25.0).forGetter(AvoidSubLevelsGoal::minTurnDegrees),
            Codec.DOUBLE.optionalFieldOf("max_turn_degrees", 80.0).forGetter(AvoidSubLevelsGoal::maxTurnDegrees),
            Codec.DOUBLE.optionalFieldOf("climb_step", 16.0).forGetter(AvoidSubLevelsGoal::climbStep)
    ).apply(instance, AvoidSubLevelsGoal::new));

    private static final int SCAN_INTERVAL = 5;
    private static final double MAX_PLAUSIBLE_SPEED = 6.0;
    private static final double MAX_COORDINATE = 1.0E6;
    private static final double SIDE_DEADBAND = 0.15;

    private static final class Threat {
        double angle;
        boolean climb;
        double climbTarget;
        String note;
    }

    private static final class State {
        final Map<UUID, double[]> history = new HashMap<>();
        long lastScan = Long.MIN_VALUE;
        Threat threat;
    }

    public static AvoidSubLevelsGoal defaults() {
        return new AvoidSubLevelsGoal(192.0, 300, 12.0, 25.0, 80.0, 16.0);
    }

    @Override
    public DriveGoalType<?> type() {
        return DriveGoals.AVOID_SUBLEVELS;
    }

    @Override
    public void apply(DriveContext context, DriveCommand command) {
        if (VehicleSpawnHold.isHeld(context.subLevel().getUniqueId())) {
            return;
        }
        var selfPosition = context.subLevel().logicalPose().position();
        if (!valid(selfPosition.x(), selfPosition.z())) {
            return;
        }
        State state = context.state(this, State::new);
        long now = context.level().getGameTime();
        if (now - state.lastScan >= SCAN_INTERVAL) {
            state.lastScan = now;
            state.threat = scan(context, state, now);
        }
        Threat threat = state.threat;
        if (threat == null) {
            return;
        }
        command.setHeading(threat.angle, threat.note);
        if (threat.climb && command.hasAltitude) {
            double ceiling = context.level().getMaxBuildHeight() - 8;
            double target = Math.min(Math.max(command.targetAltitude, threat.climbTarget), ceiling);
            command.setAltitude(target, command.altitudeTolerance, command.climbRate);
        }
    }

    private Threat scan(DriveContext context, State state, long now) {
        ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(context.level());
        if (container == null) {
            return null;
        }
        SubLevel self = context.subLevel();
        UUID selfId = self.getUniqueId();
        var selfPosition = self.logicalPose().position();
        double[] selfVelocity = velocity(state, selfId, selfPosition.x(), selfPosition.y(), selfPosition.z(), now);
        double[] selfSize = size(self);

        double headingX = context.headingX();
        double headingZ = context.headingZ();
        double headingLength = Math.hypot(headingX, headingZ);
        if (headingLength < 1.0E-6) {
            return null;
        }
        headingX /= headingLength;
        headingZ /= headingLength;

        Set<UUID> seen = new HashSet<>();
        seen.add(selfId);
        Threat best = null;
        double bestTime = Double.MAX_VALUE;

        for (SubLevel other : container.getAllSubLevels()) {
            UUID otherId = other.getUniqueId();
            if (otherId.equals(selfId)) {
                continue;
            }
            var position = other.logicalPose().position();
            if (!valid(position.x(), position.z())) {
                continue;
            }
            double rx = position.x() - selfPosition.x();
            double ry = position.y() - selfPosition.y();
            double rz = position.z() - selfPosition.z();
            if (rx * rx + ry * ry + rz * rz > scanRange * scanRange) {
                continue;
            }
            seen.add(otherId);
            double[] otherVelocity = velocity(state, otherId, position.x(), position.y(), position.z(), now);
            if (otherVelocity == null || selfVelocity == null) {
                continue;
            }

            double vx = otherVelocity[0] - selfVelocity[0];
            double vy = otherVelocity[1] - selfVelocity[1];
            double vz = otherVelocity[2] - selfVelocity[2];
            double vv = vx * vx + vy * vy + vz * vz;
            double approach = rx * vx + ry * vy + rz * vz;
            double t = 0.0;
            if (vv > 1.0E-9) {
                if (approach >= 0) {
                    continue;
                }
                t = Mth.clamp(-approach / vv, 0.0, horizonTicks);
            }
            double cx = rx + vx * t;
            double cy = ry + vy * t;
            double cz = rz + vz * t;

            double[] otherSize = size(other);
            double needHorizontal = selfSize[0] + otherSize[0] + margin;
            double needVertical = selfSize[1] + otherSize[1] + margin;
            if (Math.hypot(cx, cz) >= needHorizontal || Math.abs(cy) >= needVertical) {
                continue;
            }
            if (t >= bestTime) {
                continue;
            }
            bestTime = t;

            double urgency = 1.0 - t / Math.max(1, horizonTicks);
            double rightX = -headingZ;
            double rightZ = headingX;
            double side = rx * rightX + rz * rightZ;
            double distance = Math.hypot(rx, rz);
            boolean threatOnRight = side > SIDE_DEADBAND * distance;
            double delta = Math.toRadians(minTurnDegrees + (maxTurnDegrees - minTurnDegrees) * urgency);

            Threat threat = new Threat();
            threat.angle = context.headingAngle() + (threatOnRight ? -delta : delta);
            threat.climb = selfId.compareTo(otherId) < 0;
            threat.climbTarget = selfPosition.y() + climbStep;
            threat.note = "avoiding sub-level " + otherId.toString().substring(0, 8);
            best = threat;
        }

        state.history.keySet().retainAll(seen);
        return best;
    }

    private static double[] velocity(State state, UUID id, double x, double y, double z, long now) {
        double[] previous = state.history.put(id, new double[]{x, y, z, now});
        if (previous == null) {
            return null;
        }
        double dt = now - previous[3];
        if (dt <= 0) {
            return null;
        }
        double dx = (x - previous[0]) / dt;
        double dy = (y - previous[1]) / dt;
        double dz = (z - previous[2]) / dt;
        if (Math.sqrt(dx * dx + dy * dy + dz * dz) > MAX_PLAUSIBLE_SPEED) {
            return null;
        }
        return new double[]{dx, dy, dz};
    }

    private static double[] size(SubLevel subLevel) {
        AABB bounds = subLevel.getPlot().getBoundingBox().toAABB();
        return new double[]{Math.max(bounds.getXsize(), bounds.getZsize()) / 2.0, bounds.getYsize() / 2.0};
    }

    private static boolean valid(double x, double z) {
        return Math.abs(x) <= MAX_COORDINATE && Math.abs(z) <= MAX_COORDINATE;
    }
}