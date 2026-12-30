package com.eviesaurr.sablemobinteractions.turret;

import com.eviesaurr.sablemobinteractions.ModEntityTypes;
import com.eviesaurr.sablemobinteractions.config.Config;
import com.eviesaurr.sablemobinteractions.entity.SubLevelDummyTargetEntity;
import com.eviesaurr.sablemobinteractions.sublevel.BlockBreakTracker;
import com.eviesaurr.sablemobinteractions.sublevel.SubLevelInteraction;
import com.eviesaurr.sablemobinteractions.worldgen.vehicle.VehicleSubLevels;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

public final class TurretSubLevelTargeting {

    public enum ModuleKind { NONE, PLAYER, HOSTILE }

    public static final class State {
        private SubLevel subLevel;
        private BlockPos localPos;
        private long searchedAt = -SEARCH_INTERVAL_TICKS;
        private SubLevelDummyTargetEntity dummy;
        private UUID overrideEntityId;
        private long overrideCheckedAt = -SEARCH_INTERVAL_TICKS;
        private boolean overrideResult;
    }

    private static final int SEARCH_INTERVAL_TICKS = 10;
    private static final String ORIGIN_KEY = "smi_origin_sublevel";
    private static final ThreadLocal<UUID> FIRING_ORIGIN = new ThreadLocal<>();

    private static final Class<?> PLAYER_MODULE = load("top.ribs.scguns.block.PlayerTurretTargetingBlock");
    private static final Class<?> HOSTILE_MODULE = load("top.ribs.scguns.block.HostileTurretTargetingBlock");
    private static final Constructor<?> BULLET_CONSTRUCTOR = loadBulletConstructor();
    private static final Method SABLECAT_FIX_CHECK = loadSableCatFixCheck();

    private static final net.minecraft.sounds.SoundEvent FIRE_SOUND = loadFireSound();

    private static net.minecraft.sounds.SoundEvent loadFireSound() {
        try {
            Class<?> sounds = Class.forName("top.ribs.scguns.init.ModSounds");
            Object holder = sounds.getField("IRON_RIFLE_FIRE").get(null);
            if (holder instanceof java.util.function.Supplier<?> supplier) {
                return (net.minecraft.sounds.SoundEvent) supplier.get();
            }
            if (holder instanceof net.minecraft.core.Holder<?> reference) {
                return (net.minecraft.sounds.SoundEvent) reference.value();
            }
        } catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
            return null;
        }
        return null;
    }

    public static void playFireSound(Level level, Vec3 worldPos) {
        if (FIRE_SOUND != null) {
            level.playSound(null, worldPos.x, worldPos.y, worldPos.z, FIRE_SOUND, net.minecraft.sounds.SoundSource.BLOCKS, 2.5F, 0.7F);
        }
    }

    public static boolean isFriendlyHit(Entity bullet, Entity hit) {
        if (!(bullet.level() instanceof ServerLevel level)) {
            return false;
        }
        var data = bullet.getPersistentData();
        if (!data.hasUUID(ORIGIN_KEY)) {
            return false;
        }
        SubLevel on = locateSubLevel(level, hit);
        return on != null && on.getUniqueId().equals(data.getUUID(ORIGIN_KEY));
    }

    private TurretSubLevelTargeting() {
    }

    private static Class<?> load(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException | LinkageError e) {
            return null;
        }
    }

    private static Constructor<?> loadBulletConstructor() {
        Class<?> bullet = load("top.ribs.scguns.entity.projectile.turret.TurretProjectileEntity");
        if (bullet == null) {
            return null;
        }
        try {
            return bullet.getConstructor(Level.class);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    private static Method loadSableCatFixCheck() {
        try {
            Class<?> registry = Class.forName("eviesaurr.sablecat.fix.FixRegistry");
            return registry.getMethod("isEnabled", String.class);
        } catch (ReflectiveOperationException | LinkageError e) {
            return null;
        }
    }

    public static boolean targetingUsesWorldSpace() {
        if (SABLECAT_FIX_CHECK == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(SABLECAT_FIX_CHECK.invoke(null, "turret-targeting-fix"));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    public static ModuleKind moduleOf(Level level, BlockPos pos) {
        for (Direction direction : Direction.values()) {
            Block block = level.getBlockState(pos.relative(direction)).getBlock();
            if (PLAYER_MODULE != null && PLAYER_MODULE.isInstance(block)) {
                return ModuleKind.PLAYER;
            }
            if (HOSTILE_MODULE != null && HOSTILE_MODULE.isInstance(block)) {
                return ModuleKind.HOSTILE;
            }
        }
        return ModuleKind.NONE;
    }

    public static Vec3 resolve(State state, ServerLevel level, Vec3 from, double radius, ModuleKind kind, UUID ownId) {
        long now = level.getGameTime();
        if (now - state.searchedAt >= SEARCH_INTERVAL_TICKS) {
            state.searchedAt = now;
            Optional<SubLevelInteraction.Found> found = search(level, from, radius, kind, ownId);
            if (found.isPresent()) {
                state.subLevel = found.get().subLevel();
                state.localPos = found.get().localPos();
            } else {
                state.subLevel = null;
                state.localPos = null;
            }
        }
        if (state.subLevel == null || state.localPos == null || state.subLevel.isRemoved()) {
            state.subLevel = null;
            state.localPos = null;
            return null;
        }
        Vec3 world = SubLevelInteraction.localToWorld(state.subLevel, state.localPos);
        if (world.distanceToSqr(from) > radius * radius) {
            state.subLevel = null;
            state.localPos = null;
            return null;
        }
        return world;
    }

    public static Vec3 resolve(State state, ServerLevel level, Vec3 from, double radius, java.util.function.Supplier<Predicate<SubLevel>> filter) {
        long now = level.getGameTime();
        if (now - state.searchedAt >= SEARCH_INTERVAL_TICKS) {
            state.searchedAt = now;
            Optional<SubLevelInteraction.Found> found = SubLevelInteraction.findNearestBlock(level, from, radius, filter.get())
                    .map(TurretSubLevelTargeting::spread);
            state.subLevel = found.map(SubLevelInteraction.Found::subLevel).orElse(null);
            state.localPos = found.map(SubLevelInteraction.Found::localPos).orElse(null);
        }
        if (state.subLevel == null || state.localPos == null || state.subLevel.isRemoved()) {
            state.subLevel = null;
            state.localPos = null;
            return null;
        }
        Vec3 world = SubLevelInteraction.localToWorld(state.subLevel, state.localPos);
        if (world.distanceToSqr(from) > radius * radius) {
            state.subLevel = null;
            state.localPos = null;
            return null;
        }
        return world;
    }

    public static Set<UUID> pilotedIds(ServerLevel level, Vec3 center, double radius) {
        return mobPilotedIds(level, center, radius);
    }

    public static SubLevelDummyTargetEntity dummyFor(State state, ServerLevel level, Vec3 world) {
        if (state.dummy == null) {
            state.dummy = ModEntityTypes.TARGET_DUMMY.get().create(level);
        }
        if (state.dummy == null) {
            return null;
        }
        state.dummy.setPos(world.x, world.y - state.dummy.getBbHeight() / 2.0, world.z);
        return state.dummy;
    }

    private static Optional<SubLevelInteraction.Found> search(ServerLevel level, Vec3 from, double radius, ModuleKind kind, UUID ownId) {
        return SubLevelInteraction.findNearestBlock(level, from, radius, filterFor(level, kind, ownId, from, radius))
                .map(TurretSubLevelTargeting::spread);
    }

    private static final int SPREAD_RANGE = 3;

    private static SubLevelInteraction.Found spread(SubLevelInteraction.Found nearest) {
        SubLevel subLevel = nearest.subLevel();
        BlockPos center = nearest.localPos();
        int best = Integer.MAX_VALUE;
        java.util.List<BlockPos> pool = new java.util.ArrayList<>();
        for (int dx = -SPREAD_RANGE; dx <= SPREAD_RANGE; dx++) {
            for (int dy = -SPREAD_RANGE; dy <= SPREAD_RANGE; dy++) {
                for (int dz = -SPREAD_RANGE; dz <= SPREAD_RANGE; dz++) {
                    if (dx * dx + dy * dy + dz * dz > SPREAD_RANGE * SPREAD_RANGE) {
                        continue;
                    }
                    BlockPos candidate = center.offset(dx, dy, dz);
                    var chunk = subLevel.getPlot().getChunk(new ChunkPos(candidate));
                    if (chunk == null || chunk.getBlockState(candidate).isAir()) {
                        continue;
                    }
                    int hits = BlockBreakTracker.getHits(subLevel, candidate);
                    if (hits < best) {
                        best = hits;
                        pool.clear();
                    }
                    if (hits == best) {
                        pool.add(candidate);
                    }
                }
            }
        }
        if (pool.isEmpty()) {
            return nearest;
        }
        BlockPos picked = pool.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(pool.size()));
        return new SubLevelInteraction.Found(subLevel, picked);
    }

    private static Predicate<SubLevel> filterFor(ServerLevel level, ModuleKind kind, UUID ownId, Vec3 center, double radius) {
        if (Config.TURRETS_TARGET_ANY_SUBLEVEL.get() && kind != ModuleKind.PLAYER) {
            Set<UUID> manned = mobPilotedIds(level, center, radius);
            manned.addAll(occupiedIds(level));
            return subLevel -> {
                UUID id = subLevel.getUniqueId();
                return !id.equals(ownId) && manned.contains(id);
            };
        }
        if (kind == ModuleKind.HOSTILE) {
            Set<UUID> piloted = mobPilotedIds(level, center, radius);
            return subLevel -> {
                UUID id = subLevel.getUniqueId();
                return !id.equals(ownId) && piloted.contains(id);
            };
        }
        Set<UUID> occupied = occupiedIds(level);
        return subLevel -> {
            UUID id = subLevel.getUniqueId();
            return !id.equals(ownId) && occupied.contains(id);
        };
    }

    public static boolean shouldOverrideEntity(State state, ServerLevel level, Entity entity, ModuleKind kind, UUID ownId) {
        long now = level.getGameTime();
        if (!entity.getUUID().equals(state.overrideEntityId) || now - state.overrideCheckedAt >= SEARCH_INTERVAL_TICKS) {
            state.overrideEntityId = entity.getUUID();
            state.overrideCheckedAt = now;
            SubLevel on = locateSubLevel(level, entity);
            state.overrideResult = on != null && filterFor(level, kind, ownId, entity.position(), 4.0D).test(on);
        }
        return state.overrideResult;
    }

    public static boolean shouldOverridePlayer(State state, ServerLevel level, Entity player, UUID ownId) {
        boolean eligible = shouldOverrideEntity(state, level, player, ModuleKind.PLAYER, ownId);
        SubLevel on = locateSubLevel(level, player);
        boolean aboardOther = on != null && !on.getUniqueId().equals(ownId);
        return eligible || aboardOther;
    }

    private static Set<UUID> mobPilotedIds(ServerLevel level, Vec3 center, double radius) {
        Set<UUID> ids = new HashSet<>(VehicleSubLevels.pilotedVehicleIds(level));
        double reach = radius + 16.0D;
        AABB box = new AABB(center.x - reach, center.y - reach, center.z - reach,
                center.x + reach, center.y + reach, center.z + reach);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, box, TurretSubLevelTargeting::isSeatedMob)) {
            SubLevel on = locateSubLevel(level, mob);
            if (on != null) {
                ids.add(on.getUniqueId());
            }
        }
        return ids;
    }

    private static boolean isSeatedMob(Mob mob) {
        Entity vehicle = mob.getVehicle();
        return mob.isAlive() && vehicle != null && !(vehicle instanceof LivingEntity);
    }

    private static SubLevel locateSubLevel(ServerLevel level, Entity entity) {
        Vec3 center = entity.position().add(0.0D, entity.getBbHeight() / 2.0D, 0.0D);
        Optional<SubLevelInteraction.Found> at = SubLevelInteraction.findAt(level, center);
        if (at.isEmpty()) {
            at = SubLevelInteraction.findAtRaw(level, entity.blockPosition());
        }
        return at.map(SubLevelInteraction.Found::subLevel).orElse(null);
    }

    private static Set<UUID> occupiedIds(ServerLevel level) {
        Set<UUID> ids = new HashSet<>();
        var container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return ids;
        }
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isCreative() || player.isSpectator()) {
                continue;
            }
            Vec3 p = player.position();
            BoundingBox3d box = new BoundingBox3d(p.x - 0.5, p.y - 1.0, p.z - 0.5, p.x + 0.5, p.y + 2.0, p.z + 0.5);
            for (SubLevel subLevel : container.queryIntersecting(box)) {
                ids.add(subLevel.getUniqueId());
            }
        }
        return ids;
    }

    public static AbstractArrow newBullet(Level level) {
        if (BULLET_CONSTRUCTOR == null) {
            return null;
        }
        try {
            return (AbstractArrow) BULLET_CONSTRUCTOR.newInstance(level);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    public static void beginFiring(UUID originSubLevel) {
        if (originSubLevel == null) {
            FIRING_ORIGIN.remove();
        } else {
            FIRING_ORIGIN.set(originSubLevel);
        }
    }

    public static void endFiring() {
        FIRING_ORIGIN.remove();
    }

    public static void tagOrigin(Entity bullet) {
        UUID origin = FIRING_ORIGIN.get();
        if (origin != null) {
            bullet.getPersistentData().putUUID(ORIGIN_KEY, origin);
        }
    }

    public static void onBulletHitBlock(Entity bullet, BlockHitResult hit) {
        if (!(bullet.level() instanceof ServerLevel level)) {
            return;
        }
        Optional<SubLevelInteraction.Found> found = resolveHit(level, bullet, hit);
        if (found.isEmpty() || !Config.TURRET_BULLETS_DAMAGE_SUBLEVELS.get()) {
            return;
        }
        SubLevel subLevel = found.get().subLevel();
        var data = bullet.getPersistentData();
        if (data.hasUUID(ORIGIN_KEY) && data.getUUID(ORIGIN_KEY).equals(subLevel.getUniqueId())) {
            return;
        }

        BlockState impactState = level.getBlockState(SubLevelInteraction.toRawBlockPos(subLevel, found.get().localPos()));
        spawnImpactEffects(level, subLevel, found.get().localPos(), impactState, bullet.position());

        if (level.random.nextDouble() >= Config.TURRET_BULLET_HIT_CHANCE.get()) {
            return;
        }
        BlockBreakTracker.registerHit(subLevel, found.get().localPos(), bullet);
    }

    private static Optional<SubLevelInteraction.Found> resolveHit(ServerLevel level, Entity bullet, BlockHitResult hit) {
        Optional<SubLevelInteraction.Found> raw = SubLevelInteraction.findAtRaw(level, hit.getBlockPos());
        if (raw.isPresent()) {
            return raw;
        }
        Vec3 inside = hit.getLocation().add(bullet.getDeltaMovement().normalize().scale(0.1D));
        Optional<SubLevelInteraction.Found> byWorld = SubLevelInteraction.findAt(level, inside);
        if (byWorld.isEmpty()) {
            return byWorld;
        }
        SubLevel subLevel = byWorld.get().subLevel();
        BlockPos localPos = byWorld.get().localPos();
        var chunk = subLevel.getPlot().getChunk(new ChunkPos(localPos));
        if (chunk == null || chunk.getBlockState(localPos).isAir()) {
            return Optional.empty();
        }
        return byWorld;
    }

    private static void spawnImpactEffects(ServerLevel level, SubLevel subLevel, BlockPos localPos, BlockState state, Vec3 bulletPos) {
        Vec3 center = SubLevelInteraction.localToWorld(subLevel, localPos);
        Vec3 towardBullet = bulletPos.subtract(center);
        Vec3 at = towardBullet.lengthSqr() > 1.0E-4D ? center.add(towardBullet.normalize().scale(0.55D)) : center;

        if (!state.isAir()) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
                    at.x, at.y, at.z, 10, 0.2, 0.2, 0.2, 0.05);
        }
        level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 4, 0.12, 0.12, 0.12, 0.04);
        level.sendParticles(ParticleTypes.LAVA, at.x, at.y, at.z, 2, 0.15, 0.15, 0.15, 0.0);
        level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 3, 0.1, 0.1, 0.1, 0.02);
    }
}