package com.eviesaurr.sablemobinteractions.driving;

import com.eviesaurr.sablemobinteractions.block.MobTransmitterBlockEntity.DriveInput;

import javax.annotation.Nullable;

public final class DriveCommand {

    public boolean hasHeading;
    public double desiredAngle;
    public double throttle = 1.0;
    public boolean override;
    @Nullable
    public DriveInput steer;
    public boolean cornered;
    public double speedLimit;
    public boolean hasAltitude;
    public double targetAltitude;
    public double altitudeTolerance = 2.0;
    public double climbRate = 4.0;
    public boolean leverControl;
    public double leverHover;
    public double leverGain;
    public double leverDamping;
    public String note = "idle";

    public void limitSpeed(double limit) {
        this.speedLimit = this.speedLimit > 0 ? Math.min(this.speedLimit, limit) : limit;
    }

    public void setAltitude(double target, double tolerance, double climbRate) {
        this.hasAltitude = true;
        this.targetAltitude = target;
        this.altitudeTolerance = tolerance;
        this.climbRate = climbRate;
    }

    public void setAltitudeLever(double hover, double gain, double damping) {
        this.leverControl = true;
        this.leverHover = hover;
        this.leverGain = gain;
        this.leverDamping = damping;
    }

    public void setHeading(double angle, String note) {
        this.hasHeading = true;
        this.desiredAngle = angle;
        this.note = note;
    }
}