package com.ankh.entity.ai.brain;

import com.ankh.config.AnkhConfig;
import com.ankh.entity.ResurrectionZombieEntity;
import net.minecraft.entity.LivingEntity;

public final class TacticalDecisionSystem {

    public enum Tactic {
        MELEE_PRESS,
        MELEE_ORBIT,
        RANGED,
        RETREAT_EAT,
        BREAK_OBSTACLE,
        REPOSITION
    }

    private final ResurrectionZombieEntity mob;
    private Tactic current = Tactic.MELEE_PRESS;
    private int lockTicks;

    public TacticalDecisionSystem(ResurrectionZombieEntity mob) {
        this.mob = mob;
    }

    public Tactic current() {
        return current;
    }

    public void forceReevaluate() {
        lockTicks = 0;
    }

    public Tactic decide(LivingEntity target, boolean canSee, boolean stuck,
                         boolean wantBreak, boolean hasFoodLeft, PredictionSystem prediction) {
        if (lockTicks > 0) {
            lockTicks--;
            if (current == Tactic.RETREAT_EAT) {
                return current;
            }
            if (current == Tactic.BREAK_OBSTACLE && !canSee) {
                return current;
            }
        }

        double dSq = mob.squaredDistanceTo(target);
        float hpFrac = mob.getHealth() / mob.getMaxHealth();
        boolean lowHp = hpFrac <= AnkhConfig.get().guardianRetreatHealthFraction;
        boolean targetInLeash = mob.isWithinLeash(target);

        Tactic next;

        if (lowHp && hasFoodLeft && dSq > 6.0) {
            next = Tactic.RETREAT_EAT;
        } else if (wantBreak) {
            next = Tactic.BREAK_OBSTACLE;
        } else if (mob.hasRangedWeapon() && (!targetInLeash || dSq >= 100.0
                || (dSq >= 36.0 && prediction.movingAwayFrom(mob)))) {
            next = Tactic.RANGED;
        } else if (!canSee && dSq > 16.0) {
            next = Tactic.REPOSITION;
        } else if (dSq <= 25.0 && hpFrac < 0.65 && mob.hasShield()) {
            next = Tactic.MELEE_ORBIT;
        } else if (dSq <= 12.0 && !prediction.movingAwayFrom(mob) && mob.getRandom().nextInt(80) == 0) {
            next = Tactic.MELEE_ORBIT;
        } else if (current == Tactic.MELEE_ORBIT && lockTicks > 0) {
            next = Tactic.MELEE_ORBIT;
        } else {
            next = Tactic.MELEE_PRESS;
        }

        if (next != current) {
            current = next;
            lockTicks = switch (next) {
                case RETREAT_EAT -> 60;
                case BREAK_OBSTACLE -> 40;
                case MELEE_ORBIT -> 35 + mob.getRandom().nextInt(30);
                case RANGED -> 30;
                default -> 15;
            };
        }
        return current;
    }
}

