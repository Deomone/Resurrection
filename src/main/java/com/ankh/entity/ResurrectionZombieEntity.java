package com.ankh.entity;

import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import com.ankh.entity.ai.ReturnToAnchorGoal;
import com.ankh.session.ResurrectionManager;
import com.ankh.session.ResurrectionSession;
import com.ankh.session.ResurrectionState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.RevengeGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.goal.WanderAroundGoal;
import net.minecraft.entity.ai.goal.ZombieAttackGoal;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.Optional;
import java.util.UUID;

public class ResurrectionZombieEntity extends ZombieEntity {

    private static final TrackedData<String> OWNER_UUID =
            DataTracker.registerData(ResurrectionZombieEntity.class, TrackedDataHandlerRegistry.STRING);
    private static final TrackedData<String> OWNER_NAME =
            DataTracker.registerData(ResurrectionZombieEntity.class, TrackedDataHandlerRegistry.STRING);
    private static final TrackedData<Optional<BlockPos>> LAMP_POS =
            DataTracker.registerData(ResurrectionZombieEntity.class, TrackedDataHandlerRegistry.OPTIONAL_BLOCK_POS);
    private static final TrackedData<Boolean> LEASH_BROKEN =
            DataTracker.registerData(ResurrectionZombieEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

    public static double leashRadius() { return com.ankh.config.AnkhConfig.get().guardianSoftLeashRadius; }
    public static double maxRadius() { return com.ankh.config.AnkhConfig.get().guardianHardLeashRadius; }

    private BlockPos anchor = BlockPos.ORIGIN;
    private net.minecraft.item.ItemStack rangedWeapon = net.minecraft.item.ItemStack.EMPTY;
    private net.minecraft.item.ItemStack meleeWeapon = net.minecraft.item.ItemStack.EMPTY;
    private net.minecraft.item.ItemStack shieldStack = net.minecraft.item.ItemStack.EMPTY;
    private final java.util.List<net.minecraft.item.ItemStack> foodReserve = new java.util.ArrayList<>();
    private final java.util.List<net.minecraft.item.ItemStack> diggingTools = new java.util.ArrayList<>();
    private com.ankh.entity.ai.brain.GuardianBrain brain;
    private net.minecraft.item.ItemStack arrowStack = net.minecraft.item.ItemStack.EMPTY;
    private int shieldCooldown = 0;

    public ResurrectionZombieEntity(EntityType<? extends ZombieEntity> type, World world) {
        super(type, world);
        this.setCanPickUpLoot(false);
        this.experiencePoints = 0;
    }

    public void initialize(UUID owner, String ownerName, BlockPos anchor) {
        this.anchor = anchor.toImmutable();
        this.getDataTracker().set(OWNER_UUID, owner == null ? "" : owner.toString());
        this.getDataTracker().set(OWNER_NAME, ownerName == null ? "" : ownerName);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(OWNER_UUID, "");
        builder.add(OWNER_NAME, "");
        builder.add(LAMP_POS, Optional.empty());
        builder.add(LEASH_BROKEN, false);
    }

    public void setLampPos(BlockPos pos) {
        this.getDataTracker().set(LAMP_POS, Optional.ofNullable(pos));
    }

    public Optional<BlockPos> getLampPos() {
        return this.getDataTracker().get(LAMP_POS);
    }

    public boolean isLeashBroken() {
        return this.getDataTracker().get(LEASH_BROKEN);
    }

    public void setLeashBroken(boolean broken) {
        this.getDataTracker().set(LEASH_BROKEN, broken);
    }

    public void setRangedWeapon(net.minecraft.item.ItemStack ranged, net.minecraft.item.ItemStack melee) {
        this.rangedWeapon = ranged == null ? net.minecraft.item.ItemStack.EMPTY : ranged.copy();
        this.meleeWeapon = melee == null ? net.minecraft.item.ItemStack.EMPTY : melee.copy();
    }

    public boolean hasRangedWeapon() {
        return !this.rangedWeapon.isEmpty();
    }

    public void setShield(net.minecraft.item.ItemStack shield) {
        if (shield == null || shield.isEmpty()) {
            this.shieldStack = net.minecraft.item.ItemStack.EMPTY;
            return;
        }
        net.minecraft.item.ItemStack copy = shield.copy();
        copy.set(net.minecraft.component.DataComponentTypes.UNBREAKABLE, net.minecraft.util.Unit.INSTANCE);
        this.shieldStack = copy;
    }

    public boolean hasShield() {
        return !this.shieldStack.isEmpty();
    }

    public net.minecraft.item.ItemStack getShieldStack() {
        return this.shieldStack.copy();
    }

    public com.ankh.entity.ai.brain.GuardianBrain getGuardianBrain() {
        if (this.brain == null) {
            this.brain = new com.ankh.entity.ai.brain.GuardianBrain(this);
        }
        return this.brain;
    }

    public void setFoodReserve(java.util.List<net.minecraft.item.ItemStack> food) {
        this.foodReserve.clear();
        for (net.minecraft.item.ItemStack s : food) {
            if (!s.isEmpty()) this.foodReserve.add(s.copy());
        }
    }

    public void setArrowStack(net.minecraft.item.ItemStack arrows) {
        this.arrowStack = arrows == null || arrows.isEmpty()
                ? net.minecraft.item.ItemStack.EMPTY : arrows.copy();
    }

    public void setDiggingTools(java.util.List<net.minecraft.item.ItemStack> tools) {
        this.diggingTools.clear();
        for (net.minecraft.item.ItemStack s : tools) {
            if (!s.isEmpty()) this.diggingTools.add(s.copy());
        }
    }

    public boolean hasFoodLeft() {
        for (net.minecraft.item.ItemStack s : this.foodReserve) {
            if (!s.isEmpty()) return true;
        }
        return false;
    }

    public net.minecraft.item.ItemStack takeFoodPortion(boolean preferGolden) {
        int pick = -1;
        for (int i = 0; i < this.foodReserve.size(); i++) {
            net.minecraft.item.ItemStack s = this.foodReserve.get(i);
            if (s.isEmpty()) continue;
            boolean golden = s.isOf(net.minecraft.item.Items.GOLDEN_APPLE)
                    || s.isOf(net.minecraft.item.Items.ENCHANTED_GOLDEN_APPLE);
            if (golden == preferGolden) { pick = i; break; }
            if (pick < 0) pick = i;
        }
        if (pick < 0) return net.minecraft.item.ItemStack.EMPTY;
        net.minecraft.item.ItemStack s = this.foodReserve.get(pick);
        net.minecraft.item.ItemStack one = s.copyWithCount(1);
        s.decrement(1);
        if (s.isEmpty()) this.foodReserve.remove(pick);
        return one;
    }

    public void returnFoodPortion(net.minecraft.item.ItemStack one) {
        if (one == null || one.isEmpty()) return;
        for (net.minecraft.item.ItemStack s : this.foodReserve) {
            if (net.minecraft.item.ItemStack.areItemsAndComponentsEqual(s, one)
                    && s.getCount() < s.getMaxCount()) {
                s.increment(1);
                return;
            }
        }
        this.foodReserve.add(one.copy());
    }

    public net.minecraft.item.ItemStack bestToolFor(net.minecraft.block.BlockState state) {
        net.minecraft.item.ItemStack best = net.minecraft.item.ItemStack.EMPTY;
        float bestSpeed = 1.0f;
        for (net.minecraft.item.ItemStack tool : this.diggingTools) {
            float sp = tool.getMiningSpeedMultiplier(state);
            if (sp > bestSpeed) {
                bestSpeed = sp;
                best = tool;
            }
        }
        return best;
    }

    public boolean isWithinLeash(net.minecraft.entity.Entity e) {
        return isWithinLeash(e.getX(), e.getZ());
    }

    public boolean isWithinLeash(double x, double z) {
        if (this.anchor == null) return true;
        double dx = x - (this.anchor.getX() + 0.5);
        double dz = z - (this.anchor.getZ() + 0.5);
        return dx * dx + dz * dz <= maxRadius() * maxRadius();
    }

    public void drawRangedWeapon() {
        if (!this.rangedWeapon.isEmpty()) {
            this.equipStack(net.minecraft.entity.EquipmentSlot.MAINHAND, this.rangedWeapon.copy());
        }
        if (this.isUsingItem() && this.getActiveHand() == net.minecraft.util.Hand.OFF_HAND) {
            this.clearActiveItem();
        }
        this.equipStack(net.minecraft.entity.EquipmentSlot.OFFHAND, net.minecraft.item.ItemStack.EMPTY);
    }

    public void sheatheRangedWeapon() {
        this.equipStack(net.minecraft.entity.EquipmentSlot.MAINHAND, this.meleeWeapon.copy());
        if (this.hasShield()) {
            this.equipStack(net.minecraft.entity.EquipmentSlot.OFFHAND, this.shieldStack.copy());
        }
    }

    @Override
    public boolean damage(net.minecraft.server.world.ServerWorld world, net.minecraft.entity.damage.DamageSource source, float amount) {
        boolean result = super.damage(world, source, amount);
        if (result && this.brain != null) {
            this.brain.onHurt();
        }
        return result;
    }

    @Override
    protected void takeShieldHit(net.minecraft.server.world.ServerWorld world, net.minecraft.entity.LivingEntity attacker) {
        super.takeShieldHit(world, attacker);
        float disableSeconds = attacker.getWeaponDisableBlockingForSeconds();
        net.minecraft.item.ItemStack blocking = this.getBlockingItem();
        if (disableSeconds > 0.0f && !blocking.isEmpty()) {
            net.minecraft.component.type.BlocksAttacksComponent comp =
                    blocking.get(net.minecraft.component.DataComponentTypes.BLOCKS_ATTACKS);
            if (comp != null) {
                comp.applyShieldCooldown(world, this, disableSeconds, blocking);
            }
            if (this.isUsingItem() && this.getActiveHand() == net.minecraft.util.Hand.OFF_HAND) {
                this.clearActiveItem();
            }
            this.shieldCooldown = Math.round(disableSeconds * 20.0f);
        }
    }

    private void updateShield() {
        if (!hasShield()) return;
        if (this.brain != null && this.brain.wantsShieldDown()) return;

        boolean rangedActive = hasRangedWeapon()
                && this.isUsingItem()
                && this.getActiveHand() == net.minecraft.util.Hand.MAIN_HAND;
        if (rangedActive) {
            if (this.isUsingItem() && this.getActiveHand() == net.minecraft.util.Hand.OFF_HAND) {
                this.clearActiveItem();
            }
            return;
        }

        if (this.getEquippedStack(net.minecraft.entity.EquipmentSlot.OFFHAND).isEmpty()) {
            this.equipStack(net.minecraft.entity.EquipmentSlot.OFFHAND, this.shieldStack.copy());
        }

        if (this.shieldCooldown > 0) {
            this.shieldCooldown--;
            return;
        }

        net.minecraft.entity.LivingEntity target = this.getTarget();
        boolean threatened = target != null && target.isAlive()
                && this.squaredDistanceTo(target) <= 36.0
                && this.getVisibilityCache().canSee(target);
        boolean attacking = this.handSwinging && this.preferredHand == net.minecraft.util.Hand.MAIN_HAND;

        if (threatened && !attacking) {
            if (!this.isUsingItem()) {
                this.setCurrentHand(net.minecraft.util.Hand.OFF_HAND);
            }
        } else {
            if (this.isUsingItem() && this.getActiveHand() == net.minecraft.util.Hand.OFF_HAND) {
                this.clearActiveItem();
                this.shieldCooldown = attacking ? 6 : 0;
            }
        }
    }

    public void shootAt(net.minecraft.entity.LivingEntity target, float pullProgress) {
        if (!(this.getEntityWorld() instanceof ServerWorld)) return;
        if (multishotLevel() > 0) {
            spawnArrow(target, pullProgress, -10.0f);
            spawnArrow(target, pullProgress, 0.0f);
            spawnArrow(target, pullProgress, 10.0f);
        } else {
            spawnArrow(target, pullProgress, 0.0f);
        }
        this.playSound(net.minecraft.sound.SoundEvents.ENTITY_SKELETON_SHOOT, 1.0f,
                1.0f / (this.getRandom().nextFloat() * 0.4f + 0.8f));
    }

    private int multishotLevel() {
        if (this.rangedWeapon.isEmpty()) return 0;
        var entry = this.getRegistryManager().getOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT)
                .getOptional(net.minecraft.enchantment.Enchantments.MULTISHOT).orElse(null);
        return entry == null ? 0 : net.minecraft.enchantment.EnchantmentHelper.getLevel(entry, this.rangedWeapon);
    }

    private void spawnArrow(net.minecraft.entity.LivingEntity target, float pullProgress, float yawOffsetDeg) {
        net.minecraft.item.ItemStack arrowStack = this.arrowStack.isEmpty()
                ? new net.minecraft.item.ItemStack(net.minecraft.item.Items.ARROW)
                : this.arrowStack.copyWithCount(1);
        net.minecraft.item.ItemStack weapon = this.rangedWeapon.isEmpty()
                ? new net.minecraft.item.ItemStack(net.minecraft.item.Items.BOW) : this.rangedWeapon;
        net.minecraft.entity.projectile.PersistentProjectileEntity arrow =
                net.minecraft.entity.projectile.ProjectileUtil.createArrowProjectile(this, arrowStack, pullProgress, weapon);
        double dx = target.getX() - this.getX();
        double dy = target.getBodyY(0.3333333333333333) - arrow.getY();
        double dz = target.getZ() - this.getZ();
        double rad = Math.toRadians(yawOffsetDeg);
        double cos = Math.cos(rad), sin = Math.sin(rad);
        double rdx = dx * cos - dz * sin;
        double rdz = dx * sin + dz * cos;
        double horiz = Math.sqrt(rdx * rdx + rdz * rdz);
        int difficulty = this.getEntityWorld().getDifficulty().getId();
        arrow.setVelocity(rdx, dy + horiz * 0.2, rdz, 1.6f, (float) (14 - difficulty * 4));
        arrow.pickupType = net.minecraft.entity.projectile.PersistentProjectileEntity.PickupPermission.DISALLOWED;
        this.getEntityWorld().spawnEntity(arrow);
    }

    public Optional<UUID> getOwnerUuid() {
        String s = this.getDataTracker().get(OWNER_UUID);
        if (s == null || s.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(s));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public String getOwnerName() {
        return this.getDataTracker().get(OWNER_NAME);
    }

    public BlockPos getAnchor() {
        return anchor;
    }

    @Override
    protected void initGoals() {

        this.goalSelector.add(0, new SwimGoal(this));
        if (com.ankh.config.AnkhConfig.get().guardianSmartAi) {
            this.goalSelector.add(1, new com.ankh.entity.ai.GuardianCombatGoal(this));
        } else {
            this.goalSelector.add(1, new com.ankh.entity.ai.GuardianRangedGoal(this, 30));
            this.goalSelector.add(2, new ZombieAttackGoal(this, 1.0, false));
        }
        this.goalSelector.add(3, new ReturnToAnchorGoal(this));
        this.goalSelector.add(7, new WanderAroundGoal(this, 0.8));
        this.goalSelector.add(8, new LookAtEntityGoal(this, PlayerEntity.class, 8.0f));
        this.goalSelector.add(8, new LookAroundGoal(this));

        this.targetSelector.add(1, new RevengeGoal(this));
    }

    @Override
    protected boolean burnsInDaylight() {
        return false;
    }

    @Override
    public boolean isFireImmune() {
        return true;
    }

    @Override
    public boolean canImmediatelyDespawn(double distanceSquared) {
        return false;
    }

    @Override
    public boolean cannotDespawn() {
        return true;
    }

    @Override
    public boolean isPersistent() {
        return true;
    }

    @Override
    protected boolean canConvertInWater() {
        return false;
    }

    @Override
    public void tickMovement() {
        super.tickMovement();

        this.setAir(this.getMaxAir());

        if (this.getEntityWorld() instanceof ServerWorld __sw) drawGuardRings(__sw);

        if (!this.getEntityWorld().isClient() && this.getTarget() != null && !this.isLeashBroken()) {
            this.setLeashBroken(true);
            this.getEntityWorld().playSound(null, this.getX(), this.getY(), this.getZ(),
                    net.minecraft.sound.SoundEvents.ITEM_LEAD_BREAK,
                    net.minecraft.sound.SoundCategory.NEUTRAL, 1.0f, 1.0f);
        }

        if (!this.getEntityWorld().isClient() && anchor != null) {
            double dx = this.getX() - (anchor.getX() + 0.5);
            double dy = this.getY() - anchor.getY();
            double dz = this.getZ() - (anchor.getZ() + 0.5);
            if (dx * dx + dy * dy + dz * dz > maxRadius() * maxRadius()) {
                net.minecraft.entity.LivingEntity keepTarget = this.getTarget();
                this.getNavigation().stop();
                this.requestTeleport(anchor.getX() + 0.5, anchor.getY(), anchor.getZ() + 0.5);
                this.setVelocity(net.minecraft.util.math.Vec3d.ZERO);

                if (keepTarget != null && keepTarget.isAlive()) {
                    this.setTarget(keepTarget);
                }
            }
        }

        if (!this.getEntityWorld().isClient()) {
            updateShield();
        }
    }

    @Override
    public void onDeath(net.minecraft.entity.damage.DamageSource damageSource) {
        if (!this.getEntityWorld().isClient() && this.getEntityWorld() instanceof ServerWorld serverWorld) {
            MinecraftServer server = serverWorld.getServer();
            getOwnerUuid().ifPresent(owner -> {
                ResurrectionState state = ResurrectionState.get(server);
                ResurrectionSession session = state.get(owner);
                if (session != null && session.getPhase() == ResurrectionSession.Phase.ZOMBIE_ALIVE) {
                    ResurrectionManager.onZombieDeath(server, session, this.getEntityPos(), getOwnerName());
                }
            });
        }
        super.onDeath(damageSource);
    }

    @Override
    protected void dropLoot(net.minecraft.server.world.ServerWorld world, net.minecraft.entity.damage.DamageSource source, boolean causedByPlayer) {

    }

    @Override
    protected void dropEquipment(net.minecraft.server.world.ServerWorld world, net.minecraft.entity.damage.DamageSource source, boolean causedByPlayer) {

    }

    @Override
    protected void writeCustomData(net.minecraft.storage.WriteView view) {
        super.writeCustomData(view);
        view.putString("AnkhOwner", this.getDataTracker().get(OWNER_UUID));
        view.putString("AnkhOwnerName", getOwnerName());
        view.putInt("AnchorX", anchor.getX());
        view.putInt("AnchorY", anchor.getY());
        view.putInt("AnchorZ", anchor.getZ());
        if (!this.shieldStack.isEmpty()) {
            view.put("AnkhShield", net.minecraft.item.ItemStack.CODEC, this.shieldStack);
        }
        if (!this.foodReserve.isEmpty()) {
            view.put("AnkhFood", net.minecraft.item.ItemStack.CODEC.listOf(), java.util.List.copyOf(this.foodReserve));
        }
        if (!this.diggingTools.isEmpty()) {
            view.put("AnkhTools", net.minecraft.item.ItemStack.CODEC.listOf(), java.util.List.copyOf(this.diggingTools));
        }
        if (this.brain != null && this.brain.healPool() > 0f) {
            view.putFloat("AnkhHealPool", this.brain.healPool());
        }
        if (!this.arrowStack.isEmpty()) {
            view.put("AnkhArrow", net.minecraft.item.ItemStack.CODEC, this.arrowStack);
        }
    }

    @Override
    protected void readCustomData(net.minecraft.storage.ReadView view) {
        super.readCustomData(view);
        this.getDataTracker().set(OWNER_UUID, view.getString("AnkhOwner", ""));
        this.getDataTracker().set(OWNER_NAME, view.getString("AnkhOwnerName", ""));
        this.anchor = new BlockPos(view.getInt("AnchorX", 0), view.getInt("AnchorY", 0), view.getInt("AnchorZ", 0));
        this.shieldStack = view.read("AnkhShield", net.minecraft.item.ItemStack.CODEC).orElse(net.minecraft.item.ItemStack.EMPTY);
        this.foodReserve.clear();
        view.read("AnkhFood", net.minecraft.item.ItemStack.CODEC.listOf())
                .ifPresent(list -> list.forEach(st -> { if (!st.isEmpty()) this.foodReserve.add(st.copy()); }));
        this.diggingTools.clear();
        view.read("AnkhTools", net.minecraft.item.ItemStack.CODEC.listOf())
                .ifPresent(list -> list.forEach(st -> { if (!st.isEmpty()) this.diggingTools.add(st.copy()); }));
        float hp = view.getFloat("AnkhHealPool", 0.0f);
        if (hp > 0f) getGuardianBrain().setHealPool(hp);
        this.arrowStack = view.read("AnkhArrow", net.minecraft.item.ItemStack.CODEC)
                .orElse(net.minecraft.item.ItemStack.EMPTY);
    }
    private int guardRingTick = 0;

    private void drawGuardRings(ServerWorld sw) {
        if ((this.guardRingTick++ % 10) != 0) return;
        if (this.anchor == null) return;
        double cx = this.anchor.getX() + 0.5;
        double cz = this.anchor.getZ() + 0.5;
        int anchorY = this.anchor.getY();

        if (this.getTarget() == null) {

            ringLayer(sw, cx, cz, leashRadius(), ParticleTypes.SOUL_FIRE_FLAME, 1.5, anchorY, 0.1);
        } else {

            double[] levels = { 0.1, 1.0, 1.9 };
            for (double h : levels) {
                ringLayer(sw, cx, cz, maxRadius(), ParticleTypes.SOUL_FIRE_FLAME, 1.2, anchorY, h);
            }
        }
    }

    private static void ringLayer(ServerWorld sw, double cx, double cz, double radius,
                                  ParticleEffect particle, double spacing, int anchorY, double heightOffset) {
        int points = Math.max(8, (int) (2.0 * Math.PI * radius / spacing));
        for (int i = 0; i < points; i++) {
            double ang = (2.0 * Math.PI * i) / points;
            double x = cx + radius * Math.cos(ang);
            double z = cz + radius * Math.sin(ang);
            double groundY = groundYAt(sw, x, z, anchorY);
            sw.spawnParticles(particle, x, groundY + heightOffset, z, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    private static double groundYAt(ServerWorld w, double xd, double zd, int anchorY) {
        int x = net.minecraft.util.math.MathHelper.floor(xd);
        int z = net.minecraft.util.math.MathHelper.floor(zd);
        int top = anchorY + 4;
        int bottom = anchorY - 24;
        net.minecraft.util.math.BlockPos.Mutable m = new net.minecraft.util.math.BlockPos.Mutable();
        boolean aboveSolid = isGround(w, m.set(x, top + 1, z));
        for (int y = top; y >= bottom; y--) {
            boolean solid = isGround(w, m.set(x, y, z));
            if (solid && !aboveSolid) {
                return y + 1;
            }
            aboveSolid = solid;
        }
        return anchorY;
    }

    private static boolean isGround(ServerWorld w, net.minecraft.util.math.BlockPos p) {
        net.minecraft.block.BlockState s = w.getBlockState(p);
        if (s.isIn(net.minecraft.registry.tag.BlockTags.LEAVES)) return false;
        return !s.getCollisionShape(w, p).isEmpty();
    }
}
