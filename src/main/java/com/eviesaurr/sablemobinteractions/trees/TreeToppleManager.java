package com.eviesaurr.sablemobinteractions.trees;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;

@EventBusSubscriber(modid = "sablemobinteractions")
public final class TreeToppleManager {

    private static final int MAX_QUEUE = 16;
    private static final int RECENT_TICKS = 200;
    private static final int MAX_LEAF_STEPS = 6;
    private static final int MIN_AGE = 20;
    private static final int CALM_TICKS_NEEDED = 10;
    private static final double CALM_SPEED = 0.15;

    private static final ConcurrentLinkedQueue<Hit> QUEUE = new ConcurrentLinkedQueue<>();
    private static final Map<Long, Long> RECENT = new HashMap<>();
    private static final List<Active> ACTIVE = new ArrayList<>();

    private record Hit(ServerLevel level, BlockPos pos, double dirX, double dirZ, double speed, double momentum) {
    }

    private static final class Active {
        final ServerLevel level;
        final ServerSubLevel subLevel;
        final List<BlockPos> plotPositions;
        final double dirX;
        final double dirZ;
        final double angular;
        final double height;
        final boolean shatter;
        final boolean thinLeaves;
        int age;
        int calm;
        boolean kicked;

        Active(final ServerLevel level, final ServerSubLevel subLevel, final List<BlockPos> plotPositions, final double dirX, final double dirZ, final double angular, final double height, final boolean shatter, final boolean thinLeaves) {
            this.level = level;
            this.subLevel = subLevel;
            this.plotPositions = plotPositions;
            this.dirX = dirX;
            this.dirZ = dirZ;
            this.angular = angular;
            this.height = height;
            this.shatter = shatter;
            this.thinLeaves = thinLeaves;
        }
    }

    private TreeToppleManager() {
    }

    public static boolean queue(final ServerLevel level, final BlockPos pos, final double dirX, final double dirZ, final double speed, final double momentum) {
        if (QUEUE.size() >= MAX_QUEUE) {
            return false;
        }
        QUEUE.add(new Hit(level, pos, dirX, dirZ, speed, momentum));
        return true;
    }

    @SubscribeEvent @SuppressWarnings("resource")
    public static void onServerTick(final ServerTickEvent.Post event) {
        final long now = event.getServer().overworld().getGameTime();

        RECENT.values().removeIf(time -> now - time > RECENT_TICKS);

        int budget = TreeConfig.MAX_PER_TICK.get();
        Hit hit;
        while (budget > 0 && (hit = QUEUE.poll()) != null) {
            if (ACTIVE.size() >= TreeConfig.MAX_ACTIVE.get()) {
                break;
            }
            budget--;
            try {
                begin(hit, now);
            } catch (Throwable t) {
                SableMobInteractions.LOGGER.warn("Tree toppling failed at {}", hit.pos(), t);
            }
        }

        final Iterator<Active> iterator = ACTIVE.iterator();
        while (iterator.hasNext()) {
            final Active active = iterator.next();
            try {
                if (!tickActive(active)) {
                    iterator.remove();
                }
            } catch (Throwable t) {
                SableMobInteractions.LOGGER.warn("Tree toppling tick failed", t);
                iterator.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(final ServerStoppingEvent event) {
        QUEUE.clear();
        ACTIVE.clear();
        RECENT.clear();
    }

    private static void begin(final Hit hit, final long now) {
        final ServerLevel level = hit.level();
        if (!level.getBlockState(hit.pos()).is(BlockTags.LOGS)) {
            return;
        }

        BlockPos base = hit.pos();
        while (level.getBlockState(base.below()).is(BlockTags.LOGS)) {
            base = base.below();
        }
        final BlockState ground = level.getBlockState(base.below());
        if (ground.isAir() || !ground.getFluidState().isEmpty() || ground.is(BlockTags.LEAVES)) {
            return;
        }

        final Long last = RECENT.get(base.asLong());
        if (last != null && now - last < RECENT_TICKS) {
            return;
        }
        RECENT.put(base.asLong(), now);

        final Map<BlockPos, Integer> tree = gather(level, base);
        if (tree == null) {
            return;
        }

        final Set<BlockPos> vines = collectVines(level, tree.keySet());
        for (final BlockPos vine : vines) {
            level.destroyBlock(vine, false);
        }

        for (final BlockPos pos : tree.keySet()) {
            final BlockPos above = pos.above();
            if (!tree.containsKey(above) && level.getBlockState(above).getBlock() instanceof net.minecraft.world.level.block.SnowLayerBlock) {
                level.destroyBlock(above, false);
            }
            for (final Direction direction : Direction.Plane.HORIZONTAL) {
                final BlockPos next = pos.relative(direction);
                if (!tree.containsKey(next) && level.getBlockState(next).getBlock() instanceof CocoaBlock) {
                    level.destroyBlock(next, true);
                }
            }
        }

        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (final BlockPos pos : tree.keySet()) {
            minX = Math.min(minX, pos.getX());
            minY = Math.min(minY, pos.getY());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxY = Math.max(maxY, pos.getY());
            maxZ = Math.max(maxZ, pos.getZ());
        }

        final ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }

        final List<BlockPos> worldPositions = new ArrayList<>(tree.keySet());
        final ServerSubLevel subLevel = SubLevelAssemblyHelper.assembleBlocks(level, base, worldPositions, new BoundingBox3i(minX, minY, minZ, maxX, maxY, maxZ));

        final BlockPos plotAnchor = subLevel.getPlot().getCenterBlock();
        final List<BlockPos> plotPositions = new ArrayList<>(worldPositions.size());
        for (final BlockPos pos : worldPositions) {
            plotPositions.add(pos.subtract(base).offset(plotAnchor));
        }

        final double angular = Math.min(2.5, TreeConfig.TOPPLE_SPEED.get() + 0.06 * hit.speed());
        final double height = (maxY - base.getY() + 1) * 0.5;
        ACTIVE.add(new Active(level, subLevel, plotPositions, hit.dirX(), hit.dirZ(), angular, height, hit.momentum() >= TreeConfig.SHATTER_MOMENTUM.get(), !vines.isEmpty()));
    }

    private static Map<BlockPos, Integer> gather(final ServerLevel level, final BlockPos base) {
        final int maxLogs = TreeConfig.MAX_LOGS.get();
        final int maxBlocks = TreeConfig.MAX_BLOCKS.get();

        final Map<BlockPos, Integer> found = new LinkedHashMap<>();
        final ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
        found.put(base, 0);
        frontier.add(base);
        int logs = 1;
        int leaves = 0;

        while (!frontier.isEmpty()) {
            final BlockPos current = frontier.poll();
            final BlockState currentState = level.getBlockState(current);
            final int steps = found.get(current);

            if (currentState.is(BlockTags.LOGS)) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            if (dx == 0 && dy == 0 && dz == 0) {
                                continue;
                            }
                            final BlockPos next = current.offset(dx, dy, dz);
                            if (found.containsKey(next)) {
                                continue;
                            }
                            final BlockState nextState = level.getBlockState(next);
                            if (nextState.is(BlockTags.LOGS)) {
                                if (++logs > maxLogs) {
                                    return null;
                                }
                                found.put(next, 0);
                                frontier.add(next);
                            } else if (isNaturalLeaf(nextState)) {
                                leaves++;
                                found.put(next, 1);
                                frontier.add(next);
                            }
                            if (found.size() > maxBlocks) {
                                return null;
                            }
                        }
                    }
                }
            } else if (steps < MAX_LEAF_STEPS) {
                for (final Direction direction : Direction.values()) {
                    final BlockPos next = current.relative(direction);
                    if (found.containsKey(next)) {
                        continue;
                    }
                    if (isNaturalLeaf(level.getBlockState(next))) {
                        leaves++;
                        found.put(next, steps + 1);
                        frontier.add(next);
                        if (found.size() > maxBlocks) {
                            return null;
                        }
                    }
                }
            }
        }

        if (leaves < TreeConfig.MIN_LEAVES.get()) {
            return null;
        }
        return found;
    }

    private static Set<BlockPos> collectVines(final ServerLevel level, final Set<BlockPos> tree) {
        final Set<BlockPos> vines = new LinkedHashSet<>();
        final ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
        for (final BlockPos pos : tree) {
            for (final Direction direction : Direction.values()) {
                final BlockPos next = pos.relative(direction);
                if (!tree.contains(next) && level.getBlockState(next).getBlock() instanceof VineBlock && vines.add(next)) {
                    frontier.add(next);
                }
            }
        }
        while (!frontier.isEmpty() && vines.size() < 400) {
            final BlockPos current = frontier.poll();
            for (final Direction direction : Direction.values()) {
                final BlockPos next = current.relative(direction);
                if (!tree.contains(next) && level.getBlockState(next).getBlock() instanceof VineBlock && vines.add(next)) {
                    frontier.add(next);
                }
            }
        }
        return vines;
    }

    private static boolean isNaturalLeaf(final BlockState state) {
        return state.getBlock() instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT);
    }

    private static boolean tickActive(final Active active) {
        final ServerSubLevel subLevel = active.subLevel;
        if (subLevel.isRemoved()) {
            return false;
        }

        final ServerSubLevelContainer container = SubLevelContainer.getContainer(active.level);
        if (container == null) {
            return false;
        }
        final RigidBodyHandle handle = container.physicsSystem().getPhysicsHandle(subLevel);

        active.age++;

        if (!active.kicked) {
            final double w = active.angular;
            final Vector3d angularVelocity = new Vector3d(active.dirZ * w, 0.0, -active.dirX * w);
            final double push = w * active.height;
            final Vector3d linearVelocity = new Vector3d(active.dirX * push, 0.0, active.dirZ * push);
            handle.addLinearAndAngularVelocity(linearVelocity, angularVelocity);
            active.kicked = true;
            return true;
        }

        final Vector3d linearVelocity = handle.getLinearVelocity(new Vector3d());
        final Vector3d angularVelocity = handle.getAngularVelocity(new Vector3d());
        final double linearSpeed = linearVelocity.length();
        final double angularSpeed = angularVelocity.length();

        final double maxLinear = TreeConfig.MAX_LINEAR_SPEED.get();
        final double maxAngular = TreeConfig.MAX_ANGULAR_SPEED.get();
        if (linearSpeed > maxLinear || angularSpeed > maxAngular) {
            final Vector3d linearDelta = linearSpeed > maxLinear ? linearVelocity.mul(maxLinear / linearSpeed - 1.0, new Vector3d()) : new Vector3d();
            final Vector3d angularDelta = angularSpeed > maxAngular ? angularVelocity.mul(maxAngular / angularSpeed - 1.0, new Vector3d()) : new Vector3d();
            handle.addLinearAndAngularVelocity(linearDelta, angularDelta);
        }

        if (active.age < MIN_AGE) {
            return true;
        }

        if (active.age % 5 == 0) {
            if (linearSpeed < CALM_SPEED && angularSpeed < CALM_SPEED) {
                active.calm += 5;
            } else {
                active.calm = 0;
            }
        }

        if (active.calm >= CALM_TICKS_NEEDED || active.age >= TreeConfig.SETTLE_MAX_TICKS.get()) {
            finish(active, container);
            return false;
        }
        return true;
    }

    private static void finish(final Active active, final ServerSubLevelContainer container) {
        final ServerLevel level = active.level;
        final ServerSubLevel subLevel = active.subLevel;
        final Pose3d pose = new Pose3d(subLevel.logicalPose());

        final List<BlockPos> ordered = new ArrayList<>(active.plotPositions);
        ordered.sort((a, b) -> Boolean.compare(!level.getBlockState(a).is(BlockTags.LOGS), !level.getBlockState(b).is(BlockTags.LOGS)));

        int placed = 0;
        int dropped = 0;
        for (final BlockPos plotPos : ordered) {
            final BlockState state = level.getBlockState(plotPos);
            if (state.isAir()) {
                continue;
            }

            final Vector3d centre = new Vector3d(plotPos.getX() + 0.5, plotPos.getY() + 0.5, plotPos.getZ() + 0.5);
            pose.transformPosition(centre);
            final BlockPos target = BlockPos.containing(centre.x, centre.y, centre.z);

            BlockState result = state;
            if (state.hasProperty(BlockStateProperties.AXIS)) {
                final Direction.Axis oldAxis = state.getValue(BlockStateProperties.AXIS);
                final Vector3d direction = new Vector3d(
                        oldAxis == Direction.Axis.X ? 1.0 : 0.0,
                        oldAxis == Direction.Axis.Y ? 1.0 : 0.0,
                        oldAxis == Direction.Axis.Z ? 1.0 : 0.0);
                pose.orientation().transform(direction);
                final double ax = Math.abs(direction.x);
                final double ay = Math.abs(direction.y);
                final double az = Math.abs(direction.z);
                final Direction.Axis newAxis = ax >= ay && ax >= az ? Direction.Axis.X : (ay >= az ? Direction.Axis.Y : Direction.Axis.Z);
                result = state.setValue(BlockStateProperties.AXIS, newAxis);
            }

            if (active.thinLeaves && state.getBlock() instanceof LeavesBlock && level.random.nextDouble() >= TreeConfig.VINE_LEAF_KEEP_CHANCE.get()) {
                Block.dropResources(state, level, target);
                dropped++;
                continue;
            }

            if (active.shatter) {
                Block.dropResources(state, level, target);
                dropped++;
                continue;
            }

            final BlockState existing = level.getBlockState(target);
            final boolean free = existing.isAir() || existing.canBeReplaced() || existing.is(BlockTags.LEAVES);
            if (free && state.is(BlockTags.LOGS) || free && state.getBlock() instanceof LeavesBlock) {
                level.setBlock(target, result, 3);
                placed++;
            } else {
                Block.dropResources(state, level, target);
                dropped++;
            }
        }

        container.removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);
    }
}