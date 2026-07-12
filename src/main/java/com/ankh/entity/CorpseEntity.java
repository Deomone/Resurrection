package com.ankh.entity;

import com.ankh.item.AnkhItem;
import com.ankh.session.ResurrectionManager;
import com.ankh.session.ResurrectionSession;
import com.ankh.session.ResurrectionState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Collections;
import java.util.Optional;
import java.util.UUID;

public class CorpseEntity extends LivingEntity {

    private static final TrackedData<String> OWNER_UUID =
            DataTracker.registerData(CorpseEntity.class, TrackedDataHandlerRegistry.STRING);
    private static final TrackedData<String> OWNER_NAME =
            DataTracker.registerData(CorpseEntity.class, TrackedDataHandlerRegistry.STRING);

    public CorpseEntity(EntityType<? extends LivingEntity> type, World world) {
        super(type, world);
        this.setNoGravity(true);

        this.noClip = true;
        this.setPersistent();
    }

    public void initialize(UUID owner, String ownerName) {
        this.getDataTracker().set(OWNER_UUID, owner == null ? "" : owner.toString());
        this.getDataTracker().set(OWNER_NAME, ownerName == null ? "" : ownerName);
    }

    public void setPersistent() {

    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(OWNER_UUID, "");
        builder.add(OWNER_NAME, "");
    }

    public Optional<UUID> getOwnerUuid() {
        String v = this.getDataTracker().get(OWNER_UUID);
        if (v == null || v.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(v));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public String getOwnerName() {
        return this.getDataTracker().get(OWNER_NAME);
    }

    @Override
    public boolean damage(ServerWorld world, DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isFireImmune() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isCollidable(net.minecraft.entity.Entity other) {
        return false;
    }

    @Override
    public boolean collidesWith(net.minecraft.entity.Entity other) {
        return false;
    }

    @Override
    public void pushAwayFrom(net.minecraft.entity.Entity entity) {

    }

    @Override
    public void addVelocity(double x, double y, double z) {

    }

    @Override
    public void setVelocity(Vec3d velocity) {
        super.setVelocity(Vec3d.ZERO);
    }

    @Override
    public boolean isImmuneToExplosion(net.minecraft.world.explosion.Explosion explosion) {
        return true;
    }

    @Override
    protected void pushOutOfBlocks(double x, double y, double z) {

    }

    @Override
    public boolean handleFallDamage(double fallDistance, float damageMultiplier, DamageSource damageSource) {
        return false;
    }

    @Override
    protected net.minecraft.entity.EntityDimensions getBaseDimensions(net.minecraft.entity.EntityPose pose) {
        return net.minecraft.entity.EntityDimensions.fixed(2.6f, 0.7f);
    }

    @Override
    public float getTargetingMargin() {
        return 0.7f;
    }

    @Override
    public void tick() {
        super.tick();

        this.setVelocity(Vec3d.ZERO);
        this.noClip = true;
    }

    @Override
    public ActionResult interact(PlayerEntity player, Hand hand) {
        ItemStack stack = player.getStackInHand(hand);
        if (this.getEntityWorld().isClient()) {
            return hand == Hand.MAIN_HAND ? ActionResult.SUCCESS : ActionResult.PASS;
        }
        if (!(player instanceof ServerPlayerEntity user) || !(this.getEntityWorld() instanceof ServerWorld serverWorld)) {
            return ActionResult.PASS;
        }

        MinecraftServer server = serverWorld.getServer();
        ResurrectionState state = ResurrectionState.get(server);
        Optional<UUID> owner = getOwnerUuid();
        if (owner.isEmpty()) return ActionResult.PASS;
        ResurrectionSession session = state.get(owner.get());
        if (session == null) return ActionResult.PASS;

        if (stack.getItem() instanceof AnkhItem) {
            boolean ok = ResurrectionManager.resurrect(server, session, user);
            return ok ? ActionResult.SUCCESS : ActionResult.FAIL;
        }

        if (hand == Hand.MAIN_HAND && session.hadAnkh() && !session.isAnkhTaken()) {
            user.openHandledScreen(new net.minecraft.screen.SimpleNamedScreenHandlerFactory(
                    (syncId, playerInv, p) -> new com.ankh.screen.CorpseAnkhScreenHandler(
                            syncId, playerInv,
                            com.ankh.screen.CorpseAnkhScreenHandler.makeAnkhInventory(), session),
                    net.minecraft.text.Text.translatable("container.ankh.corpse_ankh")));
            return ActionResult.SUCCESS;
        }
        return ActionResult.PASS;
    }

    @Override
    public ItemStack getEquippedStack(EquipmentSlot slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public void equipStack(EquipmentSlot slot, ItemStack stack) {

    }

    @Override
    public Arm getMainArm() {
        return Arm.RIGHT;
    }

    @Override
    protected void writeCustomData(net.minecraft.storage.WriteView view) {
        super.writeCustomData(view);
        view.putString("AnkhOwner", this.getDataTracker().get(OWNER_UUID));
        view.putString("AnkhOwnerName", getOwnerName());
    }

    @Override
    protected void readCustomData(net.minecraft.storage.ReadView view) {
        super.readCustomData(view);
        this.getDataTracker().set(OWNER_UUID, view.getString("AnkhOwner", ""));
        this.getDataTracker().set(OWNER_NAME, view.getString("AnkhOwnerName", ""));
    }
}
