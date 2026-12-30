package com.eviesaurr.sablemobinteractions.mixin.turret;

import com.eviesaurr.sablemobinteractions.config.Config;
import com.eviesaurr.sablemobinteractions.network.EnemyTurretAimPayload;
import com.eviesaurr.sablemobinteractions.sublevel.SubLevelInteraction;
import com.eviesaurr.sablemobinteractions.turret.EnemyTurretAimAccess;
import com.eviesaurr.sablemobinteractions.turret.TurretSubLevelTargeting;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

@Pseudo
@Mixin(targets = "top.ribs.scguns.blockentity.EnemyTurretBlockEntity", remap = false)
public abstract class EnemyTurretBlockEntityMixin extends BlockEntity implements EnemyTurretAimAccess {

    @Unique
    private static final double SUBLEVEL_RADIUS = 64.0D;

    @Unique
    private static final int BASE_COOLDOWN = 40;

    @Unique
    private static final double BULLET_SPEED = 3.0D;

    @Unique
    private static final float ROTATION_SPEED = 0.45F;

    @Unique
    private static final double SYNC_RADIUS = 160.0D;

    protected EnemyTurretBlockEntityMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Shadow
    private Player target;

    @Shadow
    private float yaw;

    @Shadow
    private float pitch;

    @Shadow
    private float previousYaw;

    @Shadow
    private float previousPitch;

    @Shadow
    private double smoothedTargetX;

    @Shadow
    private double smoothedTargetY;

    @Shadow
    private double smoothedTargetZ;

    @Shadow
    private float recoilPitchOffset;

    @Shadow
    private int cooldown;

    @Shadow
    private boolean disabled;

    @Shadow
    private float damageMultiplier;

    @Shadow
    private float fireRateMultiplier;

    @Unique
    private TurretSubLevelTargeting.State sablemobinteractions$state;

    @Unique
    private boolean sablemobinteractions$armed;

    @Unique
    private Vec3 sablemobinteractions$worldAim;

    @Unique
    private Vec3 sablemobinteractions$localAim;

    @Unique
    private Vec3 sablemobinteractions$worldTurret;

    @Unique
    private SubLevel sablemobinteractions$own;

    @Unique
    private float sablemobinteractions$syncYaw;

    @Unique
    private float sablemobinteractions$syncPitch;

    @Unique
    private long sablemobinteractions$syncUntil;

    @Override
    public void setSyncedAim(float yaw, float pitch, long until) {
        this.sablemobinteractions$syncYaw = yaw;
        this.sablemobinteractions$syncPitch = pitch;
        this.sablemobinteractions$syncUntil = until;
    }

    @Inject(method = "updateRotation", at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void sablemobinteractions$prepare(CallbackInfo ci) {
        this.sablemobinteractions$armed = false;
        Level level = this.getLevel();
        if (level == null) {
            return;
        }
        if (level.isClientSide()) {
            if (this.sablemobinteractions$syncUntil > level.getGameTime()) {
                this.previousYaw = this.yaw;
                this.previousPitch = this.pitch;
                this.yaw = (this.yaw + 360.0F) % 360.0F;
                this.yaw += Mth.wrapDegrees(this.sablemobinteractions$syncYaw - this.yaw) * ROTATION_SPEED;
                this.yaw %= 360.0F;
                if (this.yaw < 0.0F) {
                    this.yaw += 360.0F;
                }
                this.pitch += (this.sablemobinteractions$syncPitch - this.pitch) * ROTATION_SPEED;
                ci.cancel();
            }
            return;
        }
        if (!(level instanceof ServerLevel serverLevel) || this.disabled) {
            return;
        }
        BlockPos pos = this.getBlockPos();
        if (!Config.ENEMY_TURRET_BLOCKS_TARGET_SUBLEVELS.get()) {
            return;
        }
        if (this.sablemobinteractions$state == null) {
            this.sablemobinteractions$state = new TurretSubLevelTargeting.State();
        }

        SubLevel own = SubLevelInteraction.findAtRaw(serverLevel, pos)
                .map(SubLevelInteraction.Found::subLevel)
                .orElse(null);
        UUID ownId = own != null ? own.getUniqueId() : null;

        if (this.target != null && !TurretSubLevelTargeting.shouldOverridePlayer(this.sablemobinteractions$state, serverLevel, this.target, ownId)) {
            return;
        }

        Vec3 rawTop = new Vec3(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D);
        Vec3 worldTurret = own != null ? own.logicalPose().transformPosition(rawTop) : rawTop;
        Vec3 aim = TurretSubLevelTargeting.resolve(this.sablemobinteractions$state, serverLevel, worldTurret, SUBLEVEL_RADIUS,
                TurretSubLevelTargeting.ModuleKind.PLAYER, ownId);
        if (aim == null) {
            return;
        }

        Vec3 localAim = own != null ? own.logicalPose().transformPositionInverse(aim) : aim;
        Vec3 steerAim = own != null && !TurretSubLevelTargeting.targetingUsesWorldSpace() ? localAim : aim;

        this.target = null;
        this.smoothedTargetX = steerAim.x;
        this.smoothedTargetY = steerAim.y;
        this.smoothedTargetZ = steerAim.z;
        this.sablemobinteractions$worldAim = aim;
        this.sablemobinteractions$localAim = localAim;
        this.sablemobinteractions$worldTurret = worldTurret;
        this.sablemobinteractions$own = own;
        this.sablemobinteractions$armed = true;
    }

    @Inject(method = "updateRotation", at = @At("RETURN"), remap = false, require = 1)
    private void sablemobinteractions$fire(CallbackInfo ci) {
        if (!this.sablemobinteractions$armed) {
            return;
        }
        this.sablemobinteractions$armed = false;
        Level level = this.getLevel();
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        BlockPos pos = this.getBlockPos();
        Vec3 worldTurret = this.sablemobinteractions$worldTurret;
        PacketDistributor.sendToPlayersNear(serverLevel, null, worldTurret.x, worldTurret.y, worldTurret.z, SYNC_RADIUS,
                new EnemyTurretAimPayload(pos, this.yaw, this.pitch));

        if (this.cooldown > 0) {
            return;
        }
        SubLevel own = this.sablemobinteractions$own;
        Vec3 aim = this.sablemobinteractions$worldAim;
        Vec3 localAim = this.sablemobinteractions$localAim;

        double dx = localAim.x - (pos.getX() + 0.5D);
        double dy = localAim.y - (pos.getY() + 1.0D);
        double dz = localAim.z - (pos.getZ() + 0.5D);
        double horizontal = Math.sqrt(dx * dx + dz * dz);

        float targetYaw = (float) (Math.atan2(dx, dz) * (180.0D / Math.PI)) + 180.0F;
        targetYaw = (targetYaw + 360.0F) % 360.0F;
        float rawPitch = (float) (Math.atan2(dy, horizontal) * (180.0D / Math.PI));
        if (rawPitch < -27.0F || rawPitch > 62.0F) {
            return;
        }
        float targetPitch = Mth.clamp(rawPitch, -25.0F, 60.0F);

        float yawDifference = Math.abs(targetYaw - this.yaw);
        if (yawDifference > 180.0F) {
            yawDifference = 360.0F - yawDifference;
        }
        float pitchDifference = Math.abs(targetPitch - this.pitch);
        double distanceSquared = dx * dx + dy * dy + dz * dz;
        if (distanceSquared < 1.69D || yawDifference >= 2.0F || pitchDifference >= 2.0F) {
            return;
        }

        TurretSubLevelTargeting.beginFiring(own != null ? own.getUniqueId() : null);
        AbstractArrow bullet;
        try {
            bullet = TurretSubLevelTargeting.newBullet(level);
        } finally {
            TurretSubLevelTargeting.endFiring();
        }
        if (bullet == null) {
            return;
        }

        double yawRad = Math.toRadians(this.yaw);
        double pitchRad = Math.toRadians(this.pitch);
        Vec3 localMuzzle = new Vec3(
                pos.getX() + 0.5D - Math.sin(yawRad) * Math.cos(pitchRad),
                pos.getY() + Math.sin(pitchRad) + 1.4D,
                pos.getZ() + 0.5D - Math.cos(yawRad) * Math.cos(pitchRad)
        );
        Vec3 muzzle = own != null ? own.logicalPose().transformPosition(localMuzzle) : localMuzzle;

        Vec3 direction = aim.subtract(muzzle).normalize();
        direction = direction.add(
                level.random.triangle(0.0D, 0.05D),
                level.random.triangle(0.0D, 0.05D),
                level.random.triangle(0.0D, 0.05D)
        ).normalize();

        bullet.setPos(muzzle.x, muzzle.y, muzzle.z);
        bullet.shoot(direction.x, direction.y, direction.z, (float) BULLET_SPEED, 0.0F);
        bullet.setBaseDamage(2.5D * this.damageMultiplier);
        level.addFreshEntity(bullet);
        TurretSubLevelTargeting.playFireSound(level, muzzle);

        this.recoilPitchOffset = 4.0F;
        this.cooldown = (int) (BASE_COOLDOWN * this.fireRateMultiplier);
    }
}