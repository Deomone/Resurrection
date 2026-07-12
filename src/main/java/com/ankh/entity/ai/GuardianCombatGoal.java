package com.ankh.entity.ai;

import com.ankh.entity.ResurrectionZombieEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.server.world.ServerWorld;

import java.util.EnumSet;

public class GuardianCombatGoal extends Goal {

    private final ResurrectionZombieEntity mob;

    public GuardianCombatGoal(ResurrectionZombieEntity mob) {
        this.mob = mob;
        this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK, Goal.Control.JUMP));
    }

    @Override
    public boolean canStart() {
        LivingEntity t = this.mob.getTarget();
        return t != null && t.isAlive();
    }

    @Override
    public boolean shouldContinue() {
        return canStart();
    }

    @Override
    public boolean shouldRunEveryTick() {
        return true;
    }

    @Override
    public void start() {
        this.mob.setAttacking(true);
        this.mob.getGuardianBrain().onCombatStart();
    }

    @Override
    public void stop() {
        this.mob.setAttacking(false);
        this.mob.getNavigation().stop();
        if (this.mob.getEntityWorld() instanceof ServerWorld sw) {
            this.mob.getGuardianBrain().onCombatEnd(sw);
        }
        this.mob.sheatheRangedWeapon();
    }

    @Override
    public void tick() {
        LivingEntity t = this.mob.getTarget();
        if (t == null) return;
        if (!(this.mob.getEntityWorld() instanceof ServerWorld sw)) return;
        this.mob.getGuardianBrain().combatTick(sw, t);
    }
}
