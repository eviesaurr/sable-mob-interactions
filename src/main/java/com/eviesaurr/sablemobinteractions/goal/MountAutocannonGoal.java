package com.eviesaurr.sablemobinteractions.goal;

import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.util.EnumSet;
import java.util.List;

public class MountAutocannonGoal extends Goal {

    private static final double SEARCH_RADIUS = 24.0D;
    private static final double REACH_SQR = 6.25D;
    private static final int GIVE_UP_TICKS = 400;
    private static final int RETRY_COOLDOWN_TICKS = 200;
    private static final double WALK_SPEED = 1.0D;
    private static final double CLOSE_TARGET_SQR = 64.0D;

    private final Mob mob;
    private PitchOrientedContraptionEntity cannon;
    private int seatIndex = -1;
    private int checkDelay;
    private int cooldown;
    private int ticksLeft;
    private int repathDelay;

    public MountAutocannonGoal(Mob mob) {
        this.mob = mob;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        this.checkDelay = mob.getRandom().nextInt(20);
    }

    @Override
    public boolean canUse() {
        if (this.mob.isPassenger() || !this.mob.isAlive()) {
            return false;
        }
        if (this.cooldown > 0) {
            this.cooldown--;
            return false;
        }
        LivingEntity target = this.mob.getTarget();
        if (target != null && target.isAlive() && this.mob.distanceToSqr(target) < CLOSE_TARGET_SQR) {
            return false;
        }
        if (--this.checkDelay > 0) {
            return false;
        }
        this.checkDelay = 20 + this.mob.getRandom().nextInt(20);
        return this.findSeat();
    }

    @Override
    public boolean canContinueToUse() {
        return this.ticksLeft > 0
                && !this.mob.isPassenger()
                && this.mob.isAlive()
                && this.cannon != null
                && this.cannon.isAlive()
                && this.seatStillFree();
    }

    @Override
    public void start() {
        this.ticksLeft = GIVE_UP_TICKS;
        this.repathDelay = 0;
    }

    @Override
    public void tick() {
        this.ticksLeft--;
        Vec3 seat = this.seatPosition();
        if (seat == null) {
            this.ticksLeft = 0;
            return;
        }
        this.mob.getLookControl().setLookAt(seat.x, seat.y, seat.z);
        if (this.mob.distanceToSqr(seat) <= REACH_SQR) {
            this.cannon.addSittingPassenger(this.mob, this.seatIndex);
            if (this.mob.isPassenger()) {
                this.mob.setPersistenceRequired();
                this.mob.getNavigation().stop();
                this.ticksLeft = 0;
            }
            return;
        }
        if (--this.repathDelay <= 0) {
            this.repathDelay = 10;
            this.mob.getNavigation().moveTo(seat.x, seat.y, seat.z, WALK_SPEED);
        }
    }

    @Override
    public void stop() {
        this.mob.getNavigation().stop();
        if (!this.mob.isPassenger()) {
            this.cooldown = RETRY_COOLDOWN_TICKS;
        }
        this.cannon = null;
        this.seatIndex = -1;
    }

    private boolean findSeat() {
        List<PitchOrientedContraptionEntity> candidates = this.mob.level().getEntitiesOfClass(
                PitchOrientedContraptionEntity.class,
                this.mob.getBoundingBox().inflate(SEARCH_RADIUS),
                entity -> entity.isAlive() && entity.getContraption() instanceof MountedAutocannonContraption);
        double best = Double.MAX_VALUE;
        PitchOrientedContraptionEntity bestCannon = null;
        int bestSeat = -1;
        for (PitchOrientedContraptionEntity candidate : candidates) {
            Contraption contraption = candidate.getContraption();
            List<BlockPos> seats = contraption.getSeats();
            for (int i = 0; i < seats.size(); i++) {
                if (contraption.getSeatMapping().containsValue(i)) {
                    continue;
                }
                Vec3 global = candidate.toGlobalVector(Vec3.atCenterOf(seats.get(i)), 1.0F);
                double distance = this.mob.distanceToSqr(global);
                if (distance < best) {
                    best = distance;
                    bestCannon = candidate;
                    bestSeat = i;
                }
            }
        }
        if (bestCannon == null) {
            return false;
        }
        this.cannon = bestCannon;
        this.seatIndex = bestSeat;
        return true;
    }

    private boolean seatStillFree() {
        Contraption contraption = this.cannon.getContraption();
        return this.seatIndex >= 0
                && this.seatIndex < contraption.getSeats().size()
                && !contraption.getSeatMapping().containsValue(this.seatIndex);
    }

    private Vec3 seatPosition() {
        Contraption contraption = this.cannon.getContraption();
        if (this.seatIndex < 0 || this.seatIndex >= contraption.getSeats().size()) {
            return null;
        }
        return this.cannon.toGlobalVector(Vec3.atCenterOf(contraption.getSeats().get(this.seatIndex)), 1.0F);
    }
}