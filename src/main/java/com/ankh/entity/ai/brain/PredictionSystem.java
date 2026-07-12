package com.ankh.entity.ai.brain;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.math.Vec3d;

public final class PredictionSystem {

    private double velX, velY, velZ;
    private double lastX, lastY, lastZ;
    private boolean hasLast;

    private double predX, predY, predZ;

    public void reset() {
        hasLast = false;
        velX = velY = velZ = 0.0;
    }

    public void track(LivingEntity target) {
        double x = target.getX(), y = target.getY(), z = target.getZ();
        if (hasLast) {
            double a = 0.35;
            velX += (x - lastX - velX) * a;
            velY += (y - lastY - velY) * a;
            velZ += (z - lastZ - velZ) * a;
        }
        lastX = x; lastY = y; lastZ = z;
        hasLast = true;
    }

    public double speedSq() {
        return velX * velX + velZ * velZ;
    }

    public void computeIntercept(MobEntity self, LivingEntity target, double selfSpeed) {
        double tx = target.getX(), ty = target.getY(), tz = target.getZ();
        if (!hasLast || selfSpeed <= 0.0) {
            predX = tx; predY = ty; predZ = tz;
            return;
        }
        double dist = Math.sqrt(self.squaredDistanceTo(target));
        double lead = Math.min(dist / Math.max(selfSpeed * 4.3, 0.1), 14.0);
        predX = tx + velX * lead;
        predY = ty;
        predZ = tz + velZ * lead;
    }

    public double predX() { return predX; }
    public double predY() { return predY; }
    public double predZ() { return predZ; }

    public boolean movingAwayFrom(MobEntity self) {
        if (!hasLast) return false;
        double dx = lastX - self.getX();
        double dz = lastZ - self.getZ();
        return dx * velX + dz * velZ > 0.02;
    }

    public Vec3d velocity() {
        return new Vec3d(velX, velY, velZ);
    }
}

