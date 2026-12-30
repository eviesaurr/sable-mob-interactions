package com.eviesaurr.sablemobinteractions.mixin.turret;

import com.eviesaurr.sablemobinteractions.config.Config;
import com.eviesaurr.sablemobinteractions.entity.SubLevelDummyTargetEntity;
import com.eviesaurr.sablemobinteractions.sublevel.SubLevelInteraction;
import com.eviesaurr.sablemobinteractions.turret.TurretSubLevelTargeting;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;
import java.util.UUID;

@Pseudo
@Mixin(targets = "top.ribs.scguns.blockentity.TurretBlockEntity", remap = false)
public abstract class TurretBlockEntityMixin {

    @Shadow
    protected LivingEntity target;

    @Shadow
    protected double smoothedTargetX;

    @Shadow
    protected double smoothedTargetY;

    @Shadow
    protected double smoothedTargetZ;

    @Shadow
    protected boolean hasSmoothedTarget;

    @Shadow
    protected double targetingRadius;

    @Unique
    private static final double SUBLEVEL_RANGE = 64.0D;

    @Unique
    private TurretSubLevelTargeting.State sablemobinteractions$state;

    @Inject(method = "findTarget", at = @At("RETURN"), remap = false)
    private void sablemobinteractions$targetSubLevels(Level level, BlockPos pos, CallbackInfo ci) {
        if (!Config.TURRETS_TARGET_SUBLEVELS.get() || !(level instanceof ServerLevel serverLevel)) {
            return;
        }
        TurretSubLevelTargeting.ModuleKind kind = TurretSubLevelTargeting.moduleOf(level, pos);
        if (kind == TurretSubLevelTargeting.ModuleKind.NONE) {
            return;
        }
        if (this.sablemobinteractions$state == null) {
            this.sablemobinteractions$state = new TurretSubLevelTargeting.State();
        }

        Optional<SubLevelInteraction.Found> ownFound = SubLevelInteraction.findAtRaw(serverLevel, pos);
        SubLevel own = ownFound.map(SubLevelInteraction.Found::subLevel).orElse(null);
        UUID ownId = own != null ? own.getUniqueId() : null;

        if (this.target != null && !TurretSubLevelTargeting.shouldOverrideEntity(this.sablemobinteractions$state, serverLevel, this.target, kind, ownId)) {
            return;
        }

        Vec3 rawTop = new Vec3(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D);
        Vec3 worldTurret = own != null ? own.logicalPose().transformPosition(rawTop) : rawTop;

        Vec3 aim = TurretSubLevelTargeting.resolve(this.sablemobinteractions$state, serverLevel, worldTurret, Math.max(this.targetingRadius, SUBLEVEL_RANGE), kind, ownId);
        if (aim == null) {
            return;
        }
        SubLevelDummyTargetEntity dummy = TurretSubLevelTargeting.dummyFor(this.sablemobinteractions$state, serverLevel, aim);
        if (dummy == null) {
            return;
        }

        Vec3 localAim = own != null && !TurretSubLevelTargeting.targetingUsesWorldSpace()
                ? own.logicalPose().transformPositionInverse(aim)
                : aim;
        this.target = dummy;
        this.smoothedTargetX = localAim.x;
        this.smoothedTargetY = localAim.y;
        this.smoothedTargetZ = localAim.z;
        this.hasSmoothedTarget = true;
    }

    @Inject(method = "fireWeapon", at = @At("HEAD"), remap = false)
    private void sablemobinteractions$beginFiring(int damageModifier, CallbackInfo ci) {
        BlockEntity self = (BlockEntity) (Object) this;
        UUID origin = null;
        if (self.getLevel() instanceof ServerLevel serverLevel) {
            origin = SubLevelInteraction.findAtRaw(serverLevel, self.getBlockPos())
                    .map(found -> found.subLevel().getUniqueId())
                    .orElse(null);
        }
        TurretSubLevelTargeting.beginFiring(origin);
    }

    @Inject(method = "fireWeapon", at = @At("RETURN"), remap = false)
    private void sablemobinteractions$endFiring(int damageModifier, CallbackInfo ci) {
        TurretSubLevelTargeting.endFiring();
    }
}