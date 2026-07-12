package com.ankh.entity.ai.brain;

import com.ankh.entity.ResurrectionZombieEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.component.type.FoodComponent;
import net.minecraft.item.BowItem;
import net.minecraft.item.ItemStack;

import java.util.List;

public final class GuardianBrain {

    private final ResurrectionZombieEntity mob;
    public final PredictionSystem prediction = new PredictionSystem();
    public final DodgeSystem dodge = new DodgeSystem();
    public final MovementController movement;
    public final CombatController combat;
    public final NavigationController navigation;
    public final TacticalDecisionSystem tactics;

    private int brainTick;
    private int seeTicks;
    private int bowCooldown;
    private int eatTicks;
    private float healPool;
    private float healRate;
    private int goldenEaten;
    private ItemStack eatingStack = ItemStack.EMPTY;

    public GuardianBrain(ResurrectionZombieEntity mob) {
        this.mob = mob;
        this.movement = new MovementController(mob, dodge);
        this.combat = new CombatController(mob);
        this.navigation = new NavigationController(mob);
        this.tactics = new TacticalDecisionSystem(mob);
    }

    private boolean seeCache;
    private int seeCacheTick = -99;

    public void onHurt() {
        combat.onHurtByTarget();
        tactics.forceReevaluate();
    }

    private boolean canSeeAny(ServerWorld level, LivingEntity target) {
        if (brainTick - seeCacheTick < 3) return seeCache;
        boolean v = mob.getVisibilityCache().canSee(target)
                || clipClear(level, target, target.getY() + 0.15)
                || clipClear(level, target, target.getY() + target.getHeight() * 0.5);
        seeCache = v;
        seeCacheTick = brainTick;
        return v;
    }

    private boolean clipClear(ServerWorld level, LivingEntity target, double ty) {
        net.minecraft.util.math.Vec3d from = mob.getEyePos();
        net.minecraft.util.math.Vec3d to = new net.minecraft.util.math.Vec3d(target.getX(), ty, target.getZ());
        return level.raycast(new net.minecraft.world.RaycastContext(from, to,
                net.minecraft.world.RaycastContext.ShapeType.COLLIDER,
                net.minecraft.world.RaycastContext.FluidHandling.NONE, mob)).getType()
                == net.minecraft.util.hit.HitResult.Type.MISS;
    }

    public void onCombatStart() {
        combat.reset();
        movement.resetStuck();
        prediction.reset();
        goldenEaten = 0;
    }

    private static boolean isGoldenApple(ItemStack stack) {
        return stack.isOf(net.minecraft.item.Items.GOLDEN_APPLE)
                || stack.isOf(net.minecraft.item.Items.ENCHANTED_GOLDEN_APPLE);
    }

    public void onCombatEnd(ServerWorld level) {
        navigation.abortMining(level);
        stopEating(false);
        if (mob.isUsingItem()) mob.clearActiveItem();
    }

    public void combatTick(ServerWorld level, LivingEntity target) {
        brainTick++;

        prediction.track(target);
        movement.trackMotion();
        dodge.tick(mob, brainTick);
        tickHealPool();

        boolean canSee = canSeeAny(level, target);
        seeTicks = canSee ? Math.min(seeTicks + 1, 40) : Math.max(seeTicks - 1, -40);

        navigation.trackReachability(target, movement.isStuck(), canSee);

        if (navigation.isMining()) {
            navigation.tickMining(level);
            if (!navigation.isMining()) {
                tactics.forceReevaluate();
                seeCacheTick = -99;
            }
            return;
        }

        if (!eatingStack.isEmpty()) {
            tickEating(level, target);
            return;
        }

        TacticalDecisionSystem.Tactic tactic = tactics.decide(
                target, canSee,
                movement.isStuck(),
                navigation.shouldBreakBlocks(),
                mob.hasFoodLeft(),
                prediction);

        switch (tactic) {
            case BREAK_OBSTACLE -> {
                if (!navigation.startMiningTowards(level, target)) {
                    navigation.repathAround(target);
                }
            }
            case RETREAT_EAT -> {
                movement.retreat(target, 1.0f);
                if (mob.squaredDistanceTo(target) > 36.0 || mob.getRandom().nextInt(30) == 0) {
                    beginEating();
                }
            }
            case RANGED -> tickRanged(level, target, canSee);
            case REPOSITION -> {
                navigation.repathAround(target);
                mob.getLookControl().lookAt(target, 30.0f, 30.0f);
            }
            case MELEE_ORBIT -> {
                ensureMeleeHands();
                movement.orbit(target, 3.1, 1.0f);
                mob.lookAtEntity(target, 30.0f, 30.0f);
                combat.tick(level, target, canSee);
            }
            case MELEE_PRESS -> {
                ensureMeleeHands();
                movement.press(target, prediction, 1.0f);
                mob.lookAtEntity(target, 30.0f, 30.0f);
                mob.getLookControl().lookAt(target, 30.0f, 30.0f);
                combat.tick(level, target, canSee);
            }
        }

        if (dodge.isEvading()) {
            dodge.applyEvasion(mob);
        }
    }

    private void ensureMeleeHands() {
        ItemStack main = mob.getEquippedStack(EquipmentSlot.MAINHAND);
        if ((mob.hasRangedWeapon() && main.getItem() instanceof BowItem) || main.isEmpty()) {
            if (mob.isUsingItem()) mob.clearActiveItem();
            mob.sheatheRangedWeapon();
        }
    }

    private void tickRanged(ServerWorld level, LivingEntity target, boolean canSee) {
        if (!(mob.getEquippedStack(EquipmentSlot.MAINHAND).getItem() instanceof BowItem)) {
            mob.drawRangedWeapon();
        }

        movement.orbit(target, 13.0, mob.isUsingItem() ? 0.45f : 0.9f);
        mob.lookAtEntity(target, 30.0f, 30.0f);
        mob.getLookControl().lookAt(target, 30.0f, 30.0f);

        if (mob.isUsingItem()) {
            if (!canSee && seeTicks < -12) {
                mob.clearActiveItem();
            } else if (canSee) {
                int useTime = mob.getItemUseTime();
                if (useTime >= 20) {
                    mob.clearActiveItem();
                    mob.shootAt(target, BowItem.getPullProgress(useTime));
                    bowCooldown = 26 + mob.getRandom().nextInt(10);
                }
            }
        } else if (--bowCooldown <= 0 && seeTicks >= -12) {
            mob.setCurrentHand(Hand.MAIN_HAND);
        }
    }

    private void beginEating() {
        if (healPool >= mob.getMaxHealth() - mob.getHealth()) return;
        ItemStack food = mob.takeFoodPortion(goldenEaten < 2);
        if (food.isEmpty()) return;
        if (isGoldenApple(food)) goldenEaten++;
        eatingStack = food;
        mob.equipStack(EquipmentSlot.MAINHAND, food.copy());
        mob.setCurrentHand(Hand.MAIN_HAND);
        eatTicks = 30;
    }

    private void tickEating(ServerWorld level, LivingEntity target) {
        movement.retreat(target, 0.7f);
        if (--eatTicks > 0) {
            if ((eatTicks & 3) == 0) {
                level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                        SoundEvents.ENTITY_GENERIC_EAT.value(), mob.getSoundCategory(), 0.6f,
                        0.9f + mob.getRandom().nextFloat() * 0.2f);
            }
            return;
        }
        finishEating(level);
    }

    private void finishEating(ServerWorld level) {
        FoodComponent food = eatingStack.get(DataComponentTypes.FOOD);
        if (food != null) {
            float instant = food.nutrition() * 0.5f;
            float regen = food.nutrition() * 0.25f;
            mob.heal(instant);
            healPool += regen;
            healRate = Math.max(healRate, regen / 40.0f);
        }
        var consumable = eatingStack.get(DataComponentTypes.CONSUMABLE);
        if (consumable != null) {
            consumable.finishConsumption(level, mob, eatingStack.copy());
        }
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                SoundEvents.ENTITY_PLAYER_BURP, mob.getSoundCategory(), 0.7f, 1.0f);
        stopEating(true);
    }

    private void stopEating(boolean consumed) {
        if (eatingStack.isEmpty()) return;
        if (!consumed && !eatingStack.isEmpty()) {
            mob.returnFoodPortion(eatingStack);
        }
        if (mob.isUsingItem()) mob.clearActiveItem();
        mob.sheatheRangedWeapon();
        eatingStack = ItemStack.EMPTY;
        eatTicks = 0;
    }

    private void tickHealPool() {
        if (healPool <= 0.0f) { healRate = 0.0f; return; }
        if (mob.getHealth() >= mob.getMaxHealth()) return;
        if (healRate <= 0.0f) healRate = 0.05f;
        float heal = Math.min(healRate, healPool);
        mob.heal(heal);
        healPool -= heal;
        if (healPool <= 0.0f) healRate = 0.0f;
    }

    public boolean wantsShieldDown() {
        return navigation.isMining() || !eatingStack.isEmpty();
    }

    public float healPool() { return healPool; }
    public void setHealPool(float v) { healPool = Math.max(0f, v); }
}

