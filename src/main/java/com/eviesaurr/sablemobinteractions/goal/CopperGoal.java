package com.eviesaurr.sablemobinteractions.goal;

import com.eviesaurr.sablemobinteractions.SableMobInteractions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.HoneycombItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.EnumSet;

public class CopperGoal extends Goal {

    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue ENABLED;
    private static final ModConfigSpec.DoubleValue CHANCE;
    private static final ModConfigSpec.IntValue RANGE;
    private static final ModConfigSpec.BooleanValue WAX;
    private static final ModConfigSpec.BooleanValue UNWAX;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        ENABLED = builder.define("enabled", true);
        CHANCE = builder.defineInRange("chance", 0.01, 0.0, 1.0);
        RANGE = builder.defineInRange("range", 8, 2, 24);
        WAX = builder.define("wax", true);
        UNWAX = builder.define("unwax", true);
        SPEC = builder.build();
    }

    private static final int SAMPLES = 200;
    private static final int TIME_LIMIT = 160;
    private static final int COOLDOWN = 2400;
    private static final double REACH_SQ = 2.8 * 2.8;

    private final Monster mob;
    private BlockPos target;
    private int elapsed;
    private int cooldownUntil;
    private BlockPos lastFlipped;

    public CopperGoal(Monster mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private static boolean enabled() {
        return !SPEC.isLoaded() || ENABLED.get();
    }

    private static double chance() {
        return SPEC.isLoaded() ? CHANCE.get() : 0.01;
    }

    private static int range() {
        return SPEC.isLoaded() ? RANGE.get() : 8;
    }

    private static boolean waxAllowed() {
        return !SPEC.isLoaded() || WAX.get();
    }

    private static boolean unwaxAllowed() {
        return !SPEC.isLoaded() || UNWAX.get();
    }

    private static Block flip(Block block) {
        if (waxAllowed()) {
            Block waxed = HoneycombItem.WAXABLES.get().get(block);
            if (waxed != null) {
                return waxed;
            }
        }
        if (unwaxAllowed()) {
            Block bare = HoneycombItem.WAX_OFF_BY_BLOCK.get().get(block);
            if (bare != null) {
                return bare;
            }
        }
        return null;
    }

    @Override
    public boolean canUse() {
        if (!enabled() || (mob.tickCount + mob.getId()) % 20 != 0 || mob.tickCount < cooldownUntil) {
            return false;
        }
        if (mob.getTarget() != null || mob.isPassenger() || mob.isVehicle() || !mob.onGround()) {
            return false;
        }
        if (mob.getRandom().nextDouble() >= chance()) {
            return false;
        }
        BlockPos found = findTarget();
        if (found == null) {
            return false;
        }
        target = found;
        return true;
    }

    private BlockPos findTarget() {
        var level = mob.level();
        int range = range();
        RandomSource random = mob.getRandom();
        BlockPos origin = mob.blockPosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < SAMPLES; i++) {
            cursor.set(
                    origin.getX() + random.nextInt(range * 2 + 1) - range,
                    origin.getY() + random.nextInt(7) - 3,
                    origin.getZ() + random.nextInt(range * 2 + 1) - range);
            if (lastFlipped != null && lastFlipped.equals(cursor)) {
                continue;
            }
            if (!level.isLoaded(cursor)) {
                continue;
            }
            if (flip(level.getBlockState(cursor).getBlock()) != null) {
                return cursor.immutable();
            }
        }
        return null;
    }

    @Override
    public boolean canContinueToUse() {
        if (target == null || elapsed >= TIME_LIMIT || mob.getTarget() != null || mob.isPassenger()) {
            return false;
        }
        return flip(mob.level().getBlockState(target).getBlock()) != null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        elapsed = 0;
        moveToTarget();
    }

    @Override
    public void stop() {
        target = null;
        mob.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (target == null) {
            return;
        }
        elapsed++;
        Vec3 centre = Vec3.atCenterOf(target);
        mob.getLookControl().setLookAt(centre);
        if (mob.getEyePosition().distanceToSqr(centre) <= REACH_SQ) {
            apply();
            target = null;
            return;
        }
        if (elapsed % 10 == 0 && mob.getNavigation().isDone()) {
            moveToTarget();
        }
    }

    private void moveToTarget() {
        mob.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 0.9);
    }

    private void apply() {
        if (!(mob.level() instanceof ServerLevel level)) {
            return;
        }
        BlockState state = level.getBlockState(target);
        Block replacement = flip(state.getBlock());
        if (replacement == null) {
            return;
        }
        boolean waxing = HoneycombItem.WAXABLES.get().containsKey(state.getBlock());
        level.setBlock(target, replacement.withPropertiesOf(state), 3);
        cooldownUntil = mob.tickCount + COOLDOWN;
        lastFlipped = target.immutable();
        mob.swing(InteractionHand.MAIN_HAND);
        if (waxing) {
            level.levelEvent(3003, target, 0);
        } else {
            level.levelEvent(3004, target, 0);
            level.playSound(null, target, SoundEvents.AXE_WAX_OFF, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
    }

    @EventBusSubscriber(modid = SableMobInteractions.MOD_ID)
    public static class Hook {

        @SubscribeEvent
        public static void onJoin(EntityJoinLevelEvent event) {
            if (event.getLevel().isClientSide()) {
                return;
            }
            if (!(event.getEntity() instanceof Monster monster)) {
                return;
            }
            boolean present = monster.goalSelector.getAvailableGoals().stream()
                    .anyMatch(wrapped -> wrapped.getGoal() instanceof CopperGoal);
            if (!present) {
                monster.goalSelector.addGoal(6, new CopperGoal(monster));
            }
        }
    }
}