package com.eviesaurr.sablemobinteractions.compat;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.entity.BlockEntity;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class VehicleCannonAssembler {

    private static final long[] PASS_AGES = {40L, 100L, 200L, 400L};

    private static final Map<UUID, Long> FIRST_SEEN = new HashMap<>();
    private static final Map<UUID, Integer> PASSES_RUN = new HashMap<>();
    private static Method assembleMethod;
    private static boolean lookedUp;
    private static Field contraptionField;
    private static boolean fieldLookedUp;

    private VehicleCannonAssembler() {
    }

    public static void tick(ServerLevel level, SubLevel subLevel) {
        UUID id = subLevel.getUniqueId();
        int run = PASSES_RUN.getOrDefault(id, 0);
        if (run >= PASS_AGES.length) {
            return;
        }
        long now = level.getGameTime();
        long first = FIRST_SEEN.computeIfAbsent(id, key -> now);
        if (now - first < PASS_AGES[run]) {
            return;
        }
        PASSES_RUN.put(id, run + 1);

        Method method = method();
        if (method == null) {
            PASSES_RUN.put(id, PASS_AGES.length);
            return;
        }

        List<BlockPos> mounts = new ArrayList<>();
        for (var holder : subLevel.getPlot().getLoadedChunks()) {
            var chunk = holder.getChunk();
            if (chunk == null) {
                continue;
            }
            for (BlockPos pos : chunk.getBlockEntitiesPos()) {
                if (level.getBlockEntity(pos) instanceof CannonMountBlockEntity) {
                    mounts.add(pos.immutable());
                }
            }
        }

        for (BlockPos pos : mounts) {
            BlockEntity entity = level.getBlockEntity(pos);
            if (!(entity instanceof CannonMountBlockEntity found)) {
                continue;
            }
            CannonMountBlockEntity mount = found;
            if (!mount.isRunning()) {
                alignMount(level, mount, pos);
                entity = level.getBlockEntity(pos);
                if (entity instanceof CannonMountBlockEntity realigned) {
                    mount = realigned;
                }
                try {
                    method.invoke(mount);
                } catch (InvocationTargetException e) {
                    SableMobInteractions.LOGGER.warn("Cannon mount at {} would not assemble: {}", pos, e.getCause() == null ? e : e.getCause().getMessage());
                } catch (Throwable t) {
                    SableMobInteractions.LOGGER.warn("Could not assemble the cannon mount at {}", pos, t);
                }
                if (!mount.isRunning()) {
                    SableMobInteractions.LOGGER.warn("Cannon mount at {} did not assemble: {}", pos, diagnose(level, mount, pos));
                    continue;
                }
            }
            crew(level, mount, pos);
        }
    }

    private static void alignMount(ServerLevel level, CannonMountBlockEntity mount, BlockPos pos) {
        try {
            var state = mount.getBlockState();
            net.minecraft.core.Direction vertical = state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.VERTICAL_DIRECTION);
            var cannonState = level.getBlockState(pos.relative(vertical, -2));
            net.minecraft.core.Direction cannonFacing = null;
            for (var property : cannonState.getProperties()) {
                if (property instanceof net.minecraft.world.level.block.state.properties.DirectionProperty dirProperty && dirProperty.getName().equals("facing")) {
                    cannonFacing = cannonState.getValue(dirProperty);
                    break;
                }
            }
            if (cannonFacing == null || !cannonFacing.getAxis().isHorizontal()) {
                return;
            }
            var facingProperty = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
            net.minecraft.core.Direction mountFacing = state.getValue(facingProperty);
            if (mountFacing.getAxis() == cannonFacing.getAxis()) {
                return;
            }
            level.setBlock(pos, state.setValue(facingProperty, cannonFacing), 3);
        } catch (Throwable t) {
            SableMobInteractions.LOGGER.warn("Could not realign the cannon mount at {}", pos, t);
        }
    }

    private static String diagnose(ServerLevel level, CannonMountBlockEntity mount, BlockPos pos) {
        try {
            var state = mount.getBlockState();
            net.minecraft.core.Direction vertical = state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.VERTICAL_DIRECTION);
            BlockPos target = pos.relative(vertical, -2);
            StringBuilder sb = new StringBuilder();
            sb.append("mount=").append(state).append(" | target ").append(target).append(" = ").append(level.getBlockState(target));
            sb.append(" | column: ");
            for (int dy = -4; dy <= 4; dy++) {
                BlockPos p = pos.above(dy);
                sb.append(dy).append(':').append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()).getPath()).append(' ');
            }
            var ex = mount.getLastAssemblyException();
            if (ex != null) {
                sb.append("| exception: ").append(ex.component.getString());
            }
            return sb.toString();
        } catch (Throwable t) {
            return "diagnostic failed: " + t;
        }
    }

    private static Method method() {
        if (!lookedUp) {
            lookedUp = true;
            try {
                Method found = CannonMountBlockEntity.class.getDeclaredMethod("assemble");
                found.setAccessible(true);
                assembleMethod = found;
            } catch (Throwable t) {
                SableMobInteractions.LOGGER.warn("Cannon mount assemble method not found, vehicle cannons will not auto assemble", t);
            }
        }
        return assembleMethod;
    }

    private static void crew(ServerLevel level, CannonMountBlockEntity mount, BlockPos pos) {
        PitchOrientedContraptionEntity cannon = contraptionOf(mount);
        if (cannon == null) {
            SableMobInteractions.LOGGER.warn("Cannon mount at {} is running but has no contraption entity yet", pos);
            return;
        }
        if (!(cannon.getContraption() instanceof MountedAutocannonContraption autocannon)) {
            return;
        }
        List<BlockPos> seats = autocannon.getSeats();
        int spawned = 0;
        for (int i = 0; i < seats.size(); i++) {
            if (autocannon.getSeatMapping().containsValue(i)) {
                continue;
            }
            Mob gunner = EntityType.ZOMBIE.create(level);
            if (gunner == null) {
                continue;
            }
            Vec3 at = cannon.toGlobalVector(Vec3.atCenterOf(seats.get(i)), 1.0F);
            gunner.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
            gunner.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            gunner.setDropChance(EquipmentSlot.HEAD, 0.0F);
            gunner.setPersistenceRequired();
            gunner.getPersistentData().putBoolean(AutocannonCrewHandler.GUNNER_KEY, true);
            level.addFreshEntity(gunner);
            cannon.addSittingPassenger(gunner, i);
            spawned++;
        }
    }

    private static PitchOrientedContraptionEntity contraptionOf(CannonMountBlockEntity mount) {
        if (!fieldLookedUp) {
            fieldLookedUp = true;
            try {
                Field found = CannonMountBlockEntity.class.getDeclaredField("mountedContraption");
                found.setAccessible(true);
                contraptionField = found;
            } catch (Throwable t) {
                SableMobInteractions.LOGGER.warn("Cannon mount contraption field not found, vehicle cannons will not get gunners", t);
            }
        }
        if (contraptionField == null) {
            return null;
        }
        try {
            return (PitchOrientedContraptionEntity) contraptionField.get(mount);
        } catch (Throwable t) {
            return null;
        }
    }
}