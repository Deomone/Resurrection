package com.ankh.entity.ai.brain;

import com.ankh.entity.ResurrectionZombieEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.entity.LivingEntity;

public final class CombatController {

    private final ResurrectionZombieEntity mob;

    private int attackCooldown;
    private int counterWindow;
    private boolean critJumpQueued;
    private int critPhase;

    public CombatController(ResurrectionZombieEntity mob) {
        this.mob = mob;
    }

    public void onHurtByTarget() {
        counterWindow = 12;
    }

    public void reset() {
        attackCooldown = 10;
        critJumpQueued = false;
        critPhase = 0;
        counterWindow = 0;
    }

    public void tick(ServerWorld level, LivingEntity target, boolean canSee) {
        if (attackCooldown > 0) attackCooldown--;
        if (counterWindow > 0) counterWindow--;

        double dSq = mob.squaredDistanceTo(target);

        if (critPhase == 0 && attackCooldown <= 2 && mob.isOnGround()
                && dSq > 4.0 && dSq < 13.0
                && mob.getRandom().nextInt(4) == 0
                && canSee) {
            critJumpQueued = true;
        }

        if (critJumpQueued && mob.isOnGround()) {
            mob.getJumpControl().setActive();
            critJumpQueued = false;
            critPhase = 1;
        }

        boolean inReach = target.getBoundingBox().squaredMagnitude(mob.getEyePos()) <= 4.0;

        if (critPhase == 1) {
            if (!mob.isOnGround() && mob.getVelocity().y < -0.02 && inReach) {
                strike(level, target, true);
                critPhase = 0;
                return;
            }
            if (mob.isOnGround() && mob.getVelocity().y <= 0.0) {
                critPhase = 0;
            }
        }

        if (inReach && counterWindow > 0 && attackCooldown <= 6) {
            strike(level, target, false);
            counterWindow = 0;
            return;
        }

        if (inReach && attackCooldown <= 0 && canSee) {
            strike(level, target, false);
        }
    }

    private static final net.minecraft.entity.attribute.EntityAttributeModifier CRIT_MODIFIER =
            new net.minecraft.entity.attribute.EntityAttributeModifier(
                    net.minecraft.util.Identifier.of("ankh", "guardian_crit"),
                    0.5,
                    net.minecraft.entity.attribute.EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    private void strike(ServerWorld level, LivingEntity target, boolean crit) {
        mob.swingHand(Hand.MAIN_HAND);
        net.minecraft.entity.attribute.EntityAttributeInstance attr =
                crit ? mob.getAttributeInstance(net.minecraft.entity.attribute.EntityAttributes.ATTACK_DAMAGE) : null;
        boolean hit;
        if (attr != null) {
            attr.addTemporaryModifier(CRIT_MODIFIER);
            try {
                hit = mob.tryAttack(level, target);
            } finally {
                attr.removeModifier(CRIT_MODIFIER);
            }
        } else {
            hit = mob.tryAttack(level, target);
        }
        if (hit && crit) {
            level.spawnParticles(ParticleTypes.CRIT,
                    target.getX(), target.getY() + target.getHeight() * 0.6, target.getZ(),
                    8, 0.3, 0.3, 0.3, 0.15);
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                    SoundEvents.ENTITY_PLAYER_ATTACK_CRIT, mob.getSoundCategory(), 0.9f, 1.0f);
        }
        attackCooldown = 15 + mob.getRandom().nextInt(7);
    }
}

