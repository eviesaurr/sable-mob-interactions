package com.eviesaurr.sablemobinteractions.trees;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.callback.BlockSubLevelCollisionCallback;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

public final class TreeToppleCallback implements BlockSubLevelCollisionCallback {
    public static final TreeToppleCallback INSTANCE = new TreeToppleCallback();

    private static final double MARGIN = 2.0;

    private TreeToppleCallback() {
    }

    public CollisionResult sable$onCollision(final BlockPos hitBlockPos, final Vector3d impactPosition, final double impactVelocity) {
        return sable$onCollision(hitBlockPos, null, impactPosition, impactVelocity);
    }

    public CollisionResult sable$onCollision(final BlockPos hitBlockPos, @Nullable final BlockPos otherHitBlockPos, final Vector3d impactPosition, final double impactVelocity) {
        if (!TreeConfig.ENABLED.get()) {
            return CollisionResult.NONE;
        }
        final SubLevelPhysicsSystem system = SubLevelPhysicsSystem.getCurrentlySteppingSystem();
        if (system == null) {
            return CollisionResult.NONE;
        }
        final ServerLevel level = system.getLevel();
        final BlockState state = level.getBlockState(hitBlockPos);
        if (!state.is(BlockTags.LOGS)) {
            return CollisionResult.NONE;
        }
        if (Sable.HELPER.getContaining(level, hitBlockPos) != null) {
            return CollisionResult.NONE;
        }
        if (impactVelocity < TreeConfig.MIN_SPEED_FLOOR.get()) {
            return CollisionResult.NONE;
        }

        final ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return CollisionResult.NONE;
        }

        ServerSubLevel best = null;
        double bestMomentum = -1.0;
        for (final ServerSubLevel candidate : container.getAllSubLevels()) {
            if (candidate.isRemoved()) {
                continue;
            }
            final BoundingBox3dc box = candidate.boundingBox();
            if (impactPosition.x < box.minX() - MARGIN || impactPosition.x > box.maxX() + MARGIN
                    || impactPosition.y < box.minY() - MARGIN || impactPosition.y > box.maxY() + MARGIN
                    || impactPosition.z < box.minZ() - MARGIN || impactPosition.z > box.maxZ() + MARGIN) {
                continue;
            }
            final double momentum = candidate.getMassTracker().getMass() * impactVelocity;
            if (momentum > bestMomentum) {
                bestMomentum = momentum;
                best = candidate;
            }
        }
        if (best == null) {
            return CollisionResult.NONE;
        }

        final double mass = best.getMassTracker().getMass();
        final double momentum = mass * impactVelocity;
        final boolean fastEnough = impactVelocity >= TreeConfig.MIN_SPEED.get();
        final boolean heavyEnough = momentum >= TreeConfig.MIN_MOMENTUM.get();

        if (!fastEnough && !heavyEnough) {
            return CollisionResult.NONE;
        }

        final Vector3d centre = best.logicalPose().position();
        final double dx = hitBlockPos.getX() + 0.5 - centre.x;
        final double dz = hitBlockPos.getZ() + 0.5 - centre.z;
        final double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 1.0E-4) {
            return CollisionResult.NONE;
        }

        if (!TreeToppleManager.queue(level, hitBlockPos.immutable(), dx / length, dz / length, impactVelocity, momentum)) {
            return CollisionResult.NONE;
        }
        return new CollisionResult(new Vector3d(), true);
    }
}