package com.eviesaurr.sablemobinteractions.compat;

import com.eviesaurr.sablemobinteractions.sublevel.SubLevelInteraction;
import com.eviesaurr.sablemobinteractions.turret.TurretSubLevelTargeting;
import com.eviesaurr.sablemobinteractions.worldgen.vehicle.VehicleSpawnHold;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;
import net.minecraft.resources.RegistryOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3dc;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.autocannon.breech.AbstractAutocannonBreechBlockEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

public final class AutocannonGunner {

    private static final double RANGE = 160.0D;
    private static final double SUBLEVEL_RANGE = 160.0D;
    private static final double VILLAGER_RANGE = 96.0D;
    private static final int RETARGET_TICKS = 10;
    private static final float YAW_STEP = 3.0F;
    private static final float PITCH_STEP = 2.0F;
    private static final float AIM_TOLERANCE = 4.0F;
    private static final int FIRE_RATE = 7;
    private static final int VILLAGER_FIRE_RATE = 15;
    private static final int VILLAGER_INTERVAL_TICKS = 40;
    private static final int VILLAGE_REFRESH_TICKS = 200;
    private static final ResourceLocation AMMO_ID = ResourceLocation.fromNamespaceAndPath("createbigcannons", "machine_gun_round");
    private static final ResourceLocation FLAK_ID = ResourceLocation.fromNamespaceAndPath("createbigcannons", "flak_autocannon_round");
    private static final ResourceLocation PROJECTILE_COMPONENT = ResourceLocation.fromNamespaceAndPath("createbigcannons", "projectile");
    private static final ResourceLocation VILLAGER_AMMO_ID = ResourceLocation.fromNamespaceAndPath("createbigcannons", "autocannon_cartridge");

    private static final Map<Mob, Gunner> GUNNERS = new WeakHashMap<>();

    private AutocannonGunner() {
    }

    private static final class Gunner {
        private final TurretSubLevelTargeting.State state = new TurretSubLevelTargeting.State();
        private LivingEntity target;
        private int retarget;
        private int cooldown;
        private Vec3 villagerAim;
        private BlockPos village;
        private int villageCheck;
    }

    public static void tick(Mob mob) {
        if (!(mob.level() instanceof ServerLevel level) || !mob.isAlive()) {
            return;
        }
        if (!(mob.getVehicle() instanceof PitchOrientedContraptionEntity cannon)
                || !(cannon.getContraption() instanceof MountedAutocannonContraption contraption)
                || !(cannon.getController() instanceof CannonMountBlockEntity)
                || cannon.getControllingPassenger() != null) {
            GUNNERS.remove(mob);
            return;
        }
        AbstractAutocannonBreechBlockEntity breech = findBreech(contraption);
        if (breech == null) {
            return;
        }
        Gunner gunner = GUNNERS.computeIfAbsent(mob, key -> new Gunner());
        if (gunner.cooldown > 0) {
            gunner.cooldown--;
        }

        SubLevel own = SubLevelInteraction.findAtRaw(level, cannon.blockPosition())
                .map(SubLevelInteraction.Found::subLevel)
                .orElse(null);
        boolean villager = cannon.getController() instanceof CannonMountBlockEntity mountEntity
                && VillageCannons.isVillageMount(level, mountEntity.getBlockPos());
        boolean defender = villager && mob instanceof Villager;
        Vec3 pivot = cannon.toGlobalVector(Vec3.atCenterOf(BlockPos.ZERO), 1.0F);
        Vec3 worldPivot = own != null ? own.logicalPose().transformPosition(pivot) : pivot;
        Vec3 worldAim = defender
                ? chooseVillagerAim(level, mob, gunner, worldPivot, own)
                : chooseAim(level, mob, gunner, worldPivot, own);
        if (worldAim == null) {
            return;
        }
        Vec3 aim = own != null ? own.logicalPose().transformPositionInverse(worldAim) : worldAim;

        boolean aimed = steer(cannon, pivot, aim);
        if (aimed) {
            if (villager) {
                breech.setFireRate(VILLAGER_FIRE_RATE);
            } else if (breech.getFireRate() <= 0) {
                breech.setFireRate(FIRE_RATE);
            }
            topUp(breech, villager);
        }
        boolean ready = aimed && gunner.cooldown <= 0 && breech.canFire();
        if (ready) {
            fire(mob, cannon);
            if (villager) {
                gunner.cooldown = VILLAGER_INTERVAL_TICKS;
            }
        }
    }

    private static AbstractAutocannonBreechBlockEntity findBreech(MountedAutocannonContraption contraption) {
        for (BlockEntity be : contraption.presentBlockEntities.values()) {
            if (be instanceof AbstractAutocannonBreechBlockEntity breech) {
                return breech;
            }
        }
        return null;
    }

    private static Vec3 chooseAim(ServerLevel level, Mob mob, Gunner gunner, Vec3 worldPivot, SubLevel own) {
        double range = own != null ? SUBLEVEL_RANGE : RANGE;
        if (gunner.target != null && (!gunner.target.isAlive() || gunner.target.distanceToSqr(worldPivot) > range * range)) {
            gunner.target = null;
        }
        if (--gunner.retarget <= 0) {
            gunner.retarget = RETARGET_TICKS;
            gunner.target = pickTarget(level, mob, worldPivot, range, own != null);
        }
        if (gunner.target != null) {
            return gunner.target.getEyePosition();
        }
        UUID ownId = own != null ? own.getUniqueId() : null;
        return TurretSubLevelTargeting.resolve(gunner.state, level, worldPivot, range, TurretSubLevelTargeting.ModuleKind.PLAYER, ownId);
    }

    private static Vec3 chooseVillagerAim(ServerLevel level, Mob mob, Gunner gunner, Vec3 worldPivot, SubLevel own) {
        if (--gunner.villageCheck <= 0) {
            gunner.villageCheck = VILLAGE_REFRESH_TICKS;
            gunner.village = VillageTrades.villageCenter(level, mob.blockPosition());
        }
        UUID ownId = own != null ? own.getUniqueId() : null;
        return TurretSubLevelTargeting.resolve(gunner.state, level, worldPivot, VILLAGER_RANGE, () -> {
            Set<UUID> hostile = TurretSubLevelTargeting.pilotedIds(level, worldPivot, VILLAGER_RANGE);
            return subLevel -> {
                UUID id = subLevel.getUniqueId();
                return !id.equals(ownId) && !VehicleSpawnHold.isHeld(id) && (hostile.contains(id) || carriesUntradedPlayer(level, gunner, subLevel));
            };
        });
    }

    private static boolean carriesUntradedPlayer(ServerLevel level, Gunner gunner, SubLevel subLevel) {
        if (gunner.village == null) {
            return false;
        }
        for (Player player : level.players()) {
            if (!player.isAlive() || player.isSpectator() || player.isCreative()) {
                continue;
            }
            if (!isOn(level, player, subLevel)) {
                continue;
            }
            if (!VillageTrades.hasTraded(level, gunner.village, player.getUUID())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOn(ServerLevel level, Player player, SubLevel subLevel) {
        UUID id = subLevel.getUniqueId();
        boolean byWorld = SubLevelInteraction.findAt(level, player.position().add(0.0D, 0.9D, 0.0D))
                .map(found -> found.subLevel().getUniqueId().equals(id))
                .orElse(false);
        if (byWorld) {
            return true;
        }
        return SubLevelInteraction.findAtRaw(level, player.blockPosition())
                .map(found -> found.subLevel().getUniqueId().equals(id))
                .orElse(false);
    }

    private static LivingEntity pickTarget(ServerLevel level, Mob mob, Vec3 worldPivot, double range, boolean onSublevel) {
        List<LivingEntity> candidates = new ArrayList<>();
        for (Player player : level.players()) {
            if (isValidPlayer(player)) {
                candidates.add(player);
            }
        }
        AABB box = new AABB(worldPivot, worldPivot).inflate(range);
        candidates.addAll(level.getEntitiesOfClass(LivingEntity.class, box,
                entity -> entity.isAlive() && (entity instanceof AbstractVillager || entity instanceof IronGolem)));
        LivingEntity own = mob.getTarget();
        if (own != null && own.isAlive() && !candidates.contains(own)) {
            candidates.add(own);
        }
        candidates.sort(Comparator.comparingDouble(entity -> entity.distanceToSqr(worldPivot)));
        for (LivingEntity candidate : candidates) {
            if (candidate.distanceToSqr(worldPivot) > range * range) {
                break;
            }
            if (hasClearView(level, mob, worldPivot, candidate, onSublevel)) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean isValidPlayer(Player player) {
        return player.isAlive() && !player.isSpectator() && !player.isCreative();
    }

    private static boolean hasClearView(ServerLevel level, Mob mob, Vec3 worldPivot, LivingEntity target, boolean onSublevel) {
        if (!onSublevel) {
            return mob.hasLineOfSight(target);
        }
        Vec3 to = target.getEyePosition();
        Vec3 direction = to.subtract(worldPivot);
        double length = direction.length();
        if (length < 4.0D) {
            return true;
        }
        Vec3 start = worldPivot.add(direction.scale(2.5D / length));
        BlockHitResult hit = level.clip(new ClipContext(start, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob));
        return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceToSqr(to) < 4.0D;
    }

    private static boolean steer(PitchOrientedContraptionEntity cannon, Vec3 pivot, Vec3 aim) {
        double dx = aim.x - pivot.x;
        double dy = aim.y - pivot.y;
        double dz = aim.z - pivot.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        if (horizontal < 1.0E-3D) {
            return false;
        }

        Direction dir = cannon.getInitialOrientation();
        boolean flag = (dir.getAxisDirection() == Direction.AxisDirection.POSITIVE) == (dir.getAxis() == Direction.Axis.X);

        float targetYaw = Mth.wrapDegrees((float) (Mth.atan2(-dx, dz) * (180.0D / Math.PI)));
        float elevation = (float) (Math.atan2(dy, horizontal) * (180.0D / Math.PI));
        elevation = Mth.clamp(elevation, -cannon.maximumDepression(), cannon.maximumElevation());
        float lookPitch = -elevation;
        float targetPitch = flag ? -lookPitch : lookPitch;

        float yawDiff = Mth.wrapDegrees(targetYaw - cannon.yaw);
        float pitchDiff = targetPitch - cannon.pitch;

        cannon.prevYaw = cannon.yaw;
        cannon.prevPitch = cannon.pitch;
        cannon.yaw = Mth.wrapDegrees(cannon.yaw + Mth.clamp(yawDiff, -YAW_STEP, YAW_STEP));
        cannon.pitch = cannon.pitch + Mth.clamp(pitchDiff, -PITCH_STEP, PITCH_STEP);
        cannon.setYRot(cannon.yaw);
        cannon.setXRot(cannon.pitch);

        return Math.abs(Mth.wrapDegrees(targetYaw - cannon.yaw)) <= AIM_TOLERANCE
                && Math.abs(targetPitch - cannon.pitch) <= AIM_TOLERANCE;
    }

    private static Mob shooter;

    static Mob currentShooter() {
        return shooter;
    }

    private static void topUp(AbstractAutocannonBreechBlockEntity breech, boolean villager) {
        if (!breech.getInputBuffer().isEmpty() || !breech.getMagazine().isEmpty()) {
            return;
        }
        ItemStack ammo;
        if (villager && breech.getLevel() != null) {
            ammo = flakCartridge(breech.getLevel().registryAccess());
        } else {
            ammo = new ItemStack(BuiltInRegistries.ITEM.get(villager ? VILLAGER_AMMO_ID : AMMO_ID));
        }
        if (!ammo.isEmpty()) {
            breech.getInputBuffer().add(ammo);
        }
    }

    private static ItemStack flakCartridge(HolderLookup.Provider registries) {
        ItemStack cartridge = new ItemStack(BuiltInRegistries.ITEM.get(VILLAGER_AMMO_ID));
        if (cartridge.isEmpty()) {
            return cartridge;
        }
        DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(PROJECTILE_COMPONENT);
        if (type == null || BuiltInRegistries.ITEM.get(FLAK_ID) == Items.AIR) {
            return cartridge;
        }
        CompoundTag item = new CompoundTag();
        item.putString("id", FLAK_ID.toString());
        item.putInt("count", 1);
        CompoundTag entry = new CompoundTag();
        entry.putInt("slot", 0);
        entry.put("item", item);
        ListTag list = new ListTag();
        list.add(entry);
        applyComponent(cartridge, type, list, registries);
        return cartridge;
    }

    private static <T> void applyComponent(ItemStack stack, DataComponentType<T> type, Tag tag, HolderLookup.Provider registries) {
        if (type.codec() == null) {
            return;
        }
        type.codec().parse(RegistryOps.create(NbtOps.INSTANCE, registries), tag).result().ifPresent(value -> stack.set(type, value));
    }

    private static void fire(Mob mob, PitchOrientedContraptionEntity cannon) {
        shooter = mob;
        try {
            cannon.tryFiringShot();
        } finally {
            shooter = null;
        }
    }
}