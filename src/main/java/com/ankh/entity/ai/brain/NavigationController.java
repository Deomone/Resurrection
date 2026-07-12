package com.ankh.entity.ai.brain;

import com.ankh.config.AnkhConfig;
import com.ankh.entity.ResurrectionZombieEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.Hand;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.Vec3d;

public final class NavigationController {

    private final ResurrectionZombieEntity mob;
    private final BlockPos.Mutable cursor = new BlockPos.Mutable();

    private BlockPos miningPos;
    private int miningTicksLeft;
    private int miningTotalTicks;
    private ItemStack savedMainHand = ItemStack.EMPTY;
    private boolean toolSwapped;
    private int noPathTicks;
    private int repathCooldown;

    public NavigationController(ResurrectionZombieEntity mob) {
        this.mob = mob;
    }

    public boolean isMining() {
        return miningPos != null;
    }

    public void trackReachability(LivingEntity target, boolean stuck, boolean canSee) {
        boolean navIdle = mob.getNavigation().isIdle();
        if (stuck || (!canSee && navIdle)) noPathTicks++;
        else if (canSee) noPathTicks = Math.max(0, noPathTicks - 2);
        if (repathCooldown > 0) repathCooldown--;
    }

    public boolean shouldBreakBlocks() {
        return AnkhConfig.get().guardianGriefing && noPathTicks >= 30 && !isMining();
    }

    public void repathAround(LivingEntity target) {
        if (repathCooldown > 0) return;
        repathCooldown = 25;
        double angle = mob.getRandom().nextDouble() * Math.PI * 2.0;
        double r = 3.0 + mob.getRandom().nextDouble() * 3.0;
        double x = target.getX() + Math.cos(angle) * r;
        double z = target.getZ() + Math.sin(angle) * r;
        mob.getNavigation().startMovingTo(x, target.getY(), z, 1.05);
    }

    public boolean startMiningTowards(ServerWorld level, LivingEntity target) {
        BlockPos pos = pickBlockToBreak(level, target);
        if (pos == null) return false;

        BlockState state = level.getBlockState(pos);
        float hardness = state.getHardness(level, pos);
        if (hardness < 0 || hardness > AnkhConfig.get().guardianMaxBlockHardness) return false;

        ItemStack tool = mob.bestToolFor(state);
        float speed = tool.isEmpty() ? 1.0f : tool.getMiningSpeedMultiplier(state);
        boolean effective = speed > 1.0f;
        int ticks = MathHelper.ceil(hardness * (effective ? 30.0f : 100.0f) / Math.max(speed, 0.5f));
        ticks = MathHelper.clamp(ticks, 5, 20 * 30);

        if (!tool.isEmpty()) {
            savedMainHand = mob.getEquippedStack(EquipmentSlot.MAINHAND).copy();
            mob.equipStack(EquipmentSlot.MAINHAND, tool.copy());
            toolSwapped = true;
        }

        miningPos = pos.toImmutable();
        miningTotalTicks = ticks;
        miningTicksLeft = ticks;
        mob.getNavigation().stop();
        return true;
    }

    public void tickMining(ServerWorld level) {
        if (miningPos == null) return;

        BlockState state = level.getBlockState(miningPos);
        if (state.isAir()) {
            finishMining(level, false);
            return;
        }

        if (mob.squaredDistanceTo(miningPos.getX() + 0.5, miningPos.getY() + 0.5, miningPos.getZ() + 0.5) > 30.0) {
            finishMining(level, false);
            return;
        }

        mob.getLookControl().lookAt(miningPos.getX() + 0.5, miningPos.getY() + 0.5, miningPos.getZ() + 0.5);
        if ((miningTicksLeft & 3) == 0) {
            mob.swingHand(Hand.MAIN_HAND);
        }

        miningTicksLeft--;
        int progress = 9 - MathHelper.clamp(miningTicksLeft * 10 / Math.max(miningTotalTicks, 1), 0, 9);
        level.setBlockBreakingInfo(mob.getId(), miningPos, progress);

        if (miningTicksLeft <= 0) {
            level.breakBlock(miningPos, true, mob);
            finishMining(level, true);
        }
    }

    private void finishMining(ServerWorld level, boolean broke) {
        if (miningPos != null) {
            level.setBlockBreakingInfo(mob.getId(), miningPos, -1);
        }
        miningPos = null;
        if (toolSwapped) {
            mob.equipStack(EquipmentSlot.MAINHAND, savedMainHand);
            savedMainHand = ItemStack.EMPTY;
            toolSwapped = false;
        }
        if (broke) noPathTicks = 12;
    }

    public void abortMining(ServerWorld level) {
        finishMining(level, false);
    }

    private BlockPos pickBlockToBreak(ServerWorld level, LivingEntity target) {
        double dy = target.getY() - mob.getY();
        double horizSq = sqr(target.getX() - mob.getX()) + sqr(target.getZ() - mob.getZ());

        if (dy < -1.5 && horizSq < 2.6) {
            cursor.set(MathHelper.floor(mob.getX()), MathHelper.floor(mob.getY()) - 1, MathHelper.floor(mob.getZ()));
            if (isBreakable(level, cursor)) return cursor.toImmutable();
        }

        if (dy > 1.8 && horizSq < 20.0) {
            cursor.set(MathHelper.floor(target.getX()), MathHelper.floor(target.getY()) - 1, MathHelper.floor(target.getZ()));
            for (int i = 0; i < 3; i++) {
                if (mob.squaredDistanceTo(cursor.getX() + 0.5, cursor.getY() + 0.5, cursor.getZ() + 0.5) <= 26.0
                        && isBreakable(level, cursor)) {
                    return cursor.toImmutable();
                }
                cursor.move(0, -1, 0);
            }
        }

        Vec3d eye = mob.getEyePos();
        Vec3d dir = new Vec3d(target.getX() - eye.x,
                (target.getY() + target.getHeight() * 0.5) - eye.y,
                target.getZ() - eye.z);
        double len = dir.length();
        if (len < 1.0e-3) return null;
        dir = dir.multiply(1.0 / len);

        double maxReach = Math.min(len, 4.2);
        for (double d = 0.8; d <= maxReach; d += 0.5) {
            int bx = MathHelper.floor(eye.x + dir.x * d);
            int by = MathHelper.floor(eye.y + dir.y * d);
            int bz = MathHelper.floor(eye.z + dir.z * d);
            cursor.set(bx, by, bz);
            if (isBreakable(level, cursor)) return cursor.toImmutable();
            cursor.set(bx, by - 1, bz);
            if (by - 1 > MathHelper.floor(mob.getY()) - 1 && isBreakable(level, cursor)) return cursor.toImmutable();
        }
        return null;
    }

    private boolean isBreakable(ServerWorld level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || !state.getFluidState().isEmpty()) return false;
        float h = state.getHardness(level, pos);
        return h >= 0 && h <= AnkhConfig.get().guardianMaxBlockHardness
                && !state.getCollisionShape(level, pos).isEmpty();
    }

    private static double sqr(double v) { return v * v; }
}

