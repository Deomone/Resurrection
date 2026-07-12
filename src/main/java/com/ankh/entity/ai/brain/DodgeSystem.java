package com.ankh.entity.ai.brain;

import net.minecraft.util.math.BlockPos;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.block.Blocks;
import net.minecraft.block.CampfireBlock;
import net.minecraft.block.AbstractFireBlock;
import net.minecraft.block.BlockState;
import net.minecraft.fluid.Fluids;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.List;

public final class DodgeSystem {

    private static final double SCAN_RANGE = 24.0;
    private static final double THREAT_RADIUS_SQ = 2.4 * 2.4;

    private int dodgeCooldown;
    private int evadeTicks;
    private double evadeX, evadeZ;
    private final BlockPos.Mutable cursor = new BlockPos.Mutable();

    public boolean isEvading() {
        return evadeTicks > 0;
    }

    public void applyEvasion(MobEntity self) {
        if (evadeTicks <= 0) return;
        evadeTicks--;
        double yaw = Math.toRadians(self.getYaw());
        double rightX = Math.cos(yaw);
        double rightZ = Math.sin(yaw);
        float dir = (evadeX * rightX + evadeZ * rightZ) >= 0.0 ? 1f : -1f;
        self.getMoveControl().strafeTo(0.05f, dir * 0.75f);
        if (self.horizontalCollision && self.isOnGround()) {
            self.getJumpControl().setActive();
        }
    }

    public void tick(MobEntity self, int brainTick) {
        if (dodgeCooldown > 0) dodgeCooldown--;
        if (dodgeCooldown > 0 || (brainTick % 3) != 0) return;

        Box box = self.getBoundingBox().expand(SCAN_RANGE, 12.0, SCAN_RANGE);
        List<ProjectileEntity> shots = self.getEntityWorld().getEntitiesByClass(ProjectileEntity.class, box,
                p -> p.getOwner() != self && p.getVelocity().lengthSquared() > 0.04);
        if (shots.isEmpty()) return;

        double cx = self.getX();
        double cy = self.getY() + self.getHeight() * 0.5;
        double cz = self.getZ();

        for (ProjectileEntity p : shots) {
            Vec3d v = p.getVelocity();
            double rx = cx - p.getX();
            double ry = cy - p.getY();
            double rz = cz - p.getZ();
            double vv = v.lengthSquared();
            if (vv < 1.0e-4) continue;
            double t = (rx * v.x + ry * v.y + rz * v.z) / vv;
            if (t < 0.0 || t > 30.0) continue;
            double mx = p.getX() + v.x * t - cx;
            double my = p.getY() + v.y * t - cy;
            double mz = p.getZ() + v.z * t - cz;
            if (mx * mx + my * my + mz * mz > THREAT_RADIUS_SQ) continue;

            double sideX = -v.z;
            double sideZ = v.x;
            double len = Math.sqrt(sideX * sideX + sideZ * sideZ);
            if (len < 1.0e-4) continue;
            double dir = ((self.getId() + brainTick / 40) & 1) == 0 ? 1.0 : -1.0;
            sideX = sideX / len * dir;
            sideZ = sideZ / len * dir;

            if (!isSafeStep(self, cx + sideX * 1.4, cz + sideZ * 1.4)) {
                sideX = -sideX;
                sideZ = -sideZ;
                if (!isSafeStep(self, cx + sideX * 1.4, cz + sideZ * 1.4)) continue;
            }

            evadeX = sideX;
            evadeZ = sideZ;
            evadeTicks = 6;
            dodgeCooldown = 12;
            return;
        }
    }

    public boolean isDangerousAt(MobEntity self, int bx, int by, int bz) {
        cursor.set(bx, by, bz);
        BlockState state = self.getEntityWorld().getBlockState(cursor);
        if (state.isAir()) {
            cursor.set(bx, by - 1, bz);
            state = self.getEntityWorld().getBlockState(cursor);
        }
        if (state.isOf(Blocks.LAVA) || state.getFluidState().isOf(Fluids.LAVA)
                || state.getFluidState().isOf(Fluids.FLOWING_LAVA)) return true;
        if (state.getBlock() instanceof AbstractFireBlock) return true;
        if (state.isOf(Blocks.MAGMA_BLOCK) || state.isOf(Blocks.CACTUS)
                || state.isOf(Blocks.SWEET_BERRY_BUSH) || state.isOf(Blocks.WITHER_ROSE)
                || state.isOf(Blocks.POWDER_SNOW) || state.isOf(Blocks.POINTED_DRIPSTONE)) return true;
        if (state.getBlock() instanceof CampfireBlock && state.get(CampfireBlock.LIT)) return true;
        return false;
    }

    public boolean isSafeStep(MobEntity self, double x, double z) {
        int bx = net.minecraft.util.math.MathHelper.floor(x);
        int by = net.minecraft.util.math.MathHelper.floor(self.getY());
        int bz = net.minecraft.util.math.MathHelper.floor(z);
        if (isDangerousAt(self, bx, by, bz)) return false;
        cursor.set(bx, by - 1, bz);
        BlockState below = self.getEntityWorld().getBlockState(cursor);
        if (below.isAir()) {
            cursor.set(bx, by - 2, bz);
            if (self.getEntityWorld().getBlockState(cursor).isAir()) return false;
        }
        return true;
    }
}

