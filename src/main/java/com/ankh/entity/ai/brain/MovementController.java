package com.ankh.entity.ai.brain;

import com.ankh.entity.ResurrectionZombieEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.entity.LivingEntity;

public final class MovementController {

    private final ResurrectionZombieEntity mob;
    private final DodgeSystem dodge;

    private boolean strafeLeft;
    private int strafeTimer;
    private int nextStrafeFlip = 14;
    private double lastX, lastZ;
    private int stuckTicks;
    private float jitterForward;
    private float jitterSide;
    private int jitterTimer;

    public MovementController(ResurrectionZombieEntity mob, DodgeSystem dodge) {
        this.mob = mob;
        this.dodge = dodge;
    }

    public void resetStuck() {
        stuckTicks = 0;
    }

    public boolean isStuck() {
        return stuckTicks >= 8;
    }

    public void trackMotion() {
        double moved = Math.abs(mob.getX() - lastX) + Math.abs(mob.getZ() - lastZ);
        lastX = mob.getX();
        lastZ = mob.getZ();
        if (moved < 0.015 && mob.getNavigation().isFollowingPath()) stuckTicks++;
        else if (moved > 0.05) stuckTicks = 0;
    }

    private void updateJitter() {
        if (--jitterTimer <= 0) {
            jitterTimer = 6 + mob.getRandom().nextInt(10);
            jitterForward = (mob.getRandom().nextFloat() - 0.5f) * 0.30f;
            jitterSide = (mob.getRandom().nextFloat() - 0.5f) * 0.34f;
        }
    }

    private void updateStrafeFlip(double minTravel) {
        strafeTimer++;
        boolean blocked = mob.horizontalCollision;
        if (strafeTimer >= nextStrafeFlip || blocked) {
            strafeLeft = !strafeLeft;
            strafeTimer = 0;
            nextStrafeFlip = 10 + mob.getRandom().nextInt(18);
            if (blocked && mob.isOnGround()) mob.getJumpControl().setActive();
        }
    }

    public void orbit(LivingEntity target, double desiredDist, float speedMul) {
        updateJitter();
        updateStrafeFlip(1.2);

        double dSq = mob.squaredDistanceTo(target);
        double d = Math.sqrt(dSq);

        float forward;
        if (d > desiredDist + 0.8) forward = 0.65f;
        else if (d < desiredDist - 0.8) forward = -0.45f;
        else forward = 0.05f;

        float side = (strafeLeft ? 1f : -1f) * 0.62f;

        forward = (forward + jitterForward) * speedMul;
        side = (side + jitterSide) * speedMul;

        clampToLeashStrafe(target, forward, side);
    }

    public void press(LivingEntity target, PredictionSystem prediction, float speedMul) {
        updateJitter();
        updateStrafeFlip(2.0);

        double dSq = mob.squaredDistanceTo(target);
        if (dSq >= 16.0) {
            prediction.computeIntercept(mob, target, mob.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.MOVEMENT_SPEED));
            double px = clampX(prediction.predX());
            double pz = clampZ(prediction.predZ());
            mob.getNavigation().startMovingTo(px, prediction.predY(), pz, speedMul);
        } else {
            mob.getNavigation().stop();
            float side = (strafeLeft ? 1f : -1f) * (0.42f + Math.abs(jitterSide) * 0.5f);
            clampToLeashStrafe(target, 0.55f + jitterForward * 0.5f, side);
        }
    }

    public void retreat(LivingEntity threat, float speedMul) {
        BlockPos a = mob.getAnchor();
        double ax = a.getX() + 0.5, az = a.getZ() + 0.5;

        double fx = mob.getX() - threat.getX();
        double fz = mob.getZ() - threat.getZ();
        double fl = Math.sqrt(fx * fx + fz * fz);
        if (fl < 1.0e-3) { fx = 1; fz = 0; fl = 1; }
        fx /= fl; fz /= fl;

        double tx = mob.getX() + fx * 8.0;
        double tz = mob.getZ() + fz * 8.0;

        double dax = tx - ax, daz = tz - az;
        double dist = Math.sqrt(dax * dax + daz * daz);
        double lim = ResurrectionZombieEntity.maxRadius() * 0.85;
        if (dist > lim) {
            tx = ax + dax / dist * lim;
            tz = az + daz / dist * lim;
        }

        if (!dodge.isSafeStep(mob, tx, tz)) {
            tx = ax; tz = az;
        }

        mob.getNavigation().startMovingTo(tx, mob.getY(), tz, speedMul);
    }

    private void clampToLeashStrafe(LivingEntity target, float forward, float side) {
        if (!mob.isWithinLeash(mob.getX(), mob.getZ())) {
            BlockPos a = mob.getAnchor();
            mob.getNavigation().startMovingTo(a.getX() + 0.5, a.getY(), a.getZ() + 0.5, 1.1);
            return;
        }
        double look = Math.toRadians(mob.getYaw());
        double stepX = -Math.sin(look) * forward + Math.cos(look) * side;
        double stepZ = Math.cos(look) * forward + Math.sin(look) * side;
        double nx = mob.getX() + stepX * 1.5;
        double nz = mob.getZ() + stepZ * 1.5;
        if (!mob.isWithinLeash(nx, nz) || !dodge.isSafeStep(mob, nx, nz)) {
            side = -side;
            forward = forward * 0.3f;
            strafeLeft = !strafeLeft;
            strafeTimer = 0;
        }
        float len = (float) Math.sqrt(forward * forward + side * side);
        if (len > 0.7f) {
            forward = forward / len * 0.7f;
            side = side / len * 0.7f;
        }
        mob.getLookControl().lookAt(target, 30.0f, 30.0f);
        mob.getMoveControl().strafeTo(forward, side);
    }

    private double clampX(double x) {
        BlockPos a = mob.getAnchor();
        double ax = a.getX() + 0.5;
        double r = ResurrectionZombieEntity.maxRadius() * 0.95;
        return MathHelper.clamp(x, ax - r, ax + r);
    }

    private double clampZ(double z) {
        BlockPos a = mob.getAnchor();
        double az = a.getZ() + 0.5;
        double r = ResurrectionZombieEntity.maxRadius() * 0.95;
        return MathHelper.clamp(z, az - r, az + r);
    }
}

