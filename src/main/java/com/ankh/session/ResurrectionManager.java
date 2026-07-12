package com.ankh.session;

import com.ankh.AnkhResurrection;
import com.ankh.entity.CorpseEntity;
import com.ankh.entity.ResurrectionZombieEntity;
import com.ankh.network.ModNetworking;
import com.ankh.registry.ModEntities;
import com.ankh.registry.ModItems;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;

import java.util.UUID;

public final class ResurrectionManager {

    private ResurrectionManager() {}

    public static ServerWorld worldFor(MinecraftServer server, ResurrectionSession session) {
        Identifier dimId = Identifier.tryParse(session.getDimensionId());
        if (dimId != null) {
            RegistryKey<World> key = RegistryKey.of(RegistryKeys.WORLD, dimId);
            ServerWorld world = server.getWorld(key);
            if (world != null) return world;
        }
        return server.getOverworld();
    }

    public static Entity findEntity(MinecraftServer server, UUID uuid) {
        if (uuid == null) return null;
        for (ServerWorld world : server.getWorlds()) {
            Entity e = world.getEntity(uuid);
            if (e != null) return e;
        }
        return null;
    }

    public static void spawnZombie(MinecraftServer server, ResurrectionSession session, String ownerName) {
        ServerWorld world = worldFor(server, session);
        BlockPos pos = session.getDeathPos();
        session.setGroundedPos(pos);

        ResurrectionZombieEntity zombie = ModEntities.RESURRECTION_ZOMBIE.create(world, net.minecraft.entity.SpawnReason.EVENT);
        if (zombie == null) return;

        zombie.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0f, 0f);
        zombie.initialize(session.getOwner(), ownerName, pos);
        zombie.setPersistent();

        equipFromSnapshot(zombie, session.getStoredData(), server);

        world.spawnEntity(zombie);
        session.setZombieUuid(zombie.getUuid());

        try {
            com.ankh.entity.LampEntity lamp = ModEntities.LAMP.create(world, net.minecraft.entity.SpawnReason.EVENT);
            if (lamp != null) {
                lamp.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0f, 0f);
                world.spawnEntity(lamp);
            }
            BlockPos lightPos = pos.up(3);
            if (world.getBlockState(lightPos).isAir()) {
                world.setBlockState(lightPos, net.minecraft.block.Blocks.LIGHT.getDefaultState()
                        .with(net.minecraft.block.LightBlock.LEVEL_15, 15));
            }
            zombie.setLampPos(pos);
        } catch (Exception e) {
            AnkhResurrection.LOGGER.error("[Ankh] Failed to place death lamp", e);
        }
        AnkhResurrection.LOGGER.info("[Ankh] Spawned Resurrection Zombie for {} at {}", ownerName, pos);
    }

    private static void equipFromSnapshot(ResurrectionZombieEntity zombie, StoredPlayerData data, MinecraftServer server) {
        var registries = server.getRegistryManager();

        ItemStack head = data.getEquipmentStack(registries, EquipmentSlot.HEAD);
        ItemStack chest = data.getEquipmentStack(registries, EquipmentSlot.CHEST);
        ItemStack legs = data.getEquipmentStack(registries, EquipmentSlot.LEGS);
        ItemStack feet = data.getEquipmentStack(registries, EquipmentSlot.FEET);
        ItemStack offhand = data.getEquipmentStack(registries, EquipmentSlot.OFFHAND);
        ItemStack main = data.getHighestDamageWeapon(registries);

        zombie.equipStack(EquipmentSlot.HEAD, head.copy());
        zombie.equipStack(EquipmentSlot.CHEST, chest.copy());
        zombie.equipStack(EquipmentSlot.LEGS, legs.copy());
        zombie.equipStack(EquipmentSlot.FEET, feet.copy());
        zombie.equipStack(EquipmentSlot.MAINHAND, main.copy());
        zombie.equipStack(EquipmentSlot.OFFHAND, offhand.copy());

        ItemStack ranged = data.getFirstRangedWeapon(registries);
        zombie.setRangedWeapon(ranged, main);

        ItemStack shield = data.getFirstShield(registries);
        zombie.setShield(shield);
        if (!shield.isEmpty() && ranged.isEmpty()) {
            zombie.equipStack(EquipmentSlot.OFFHAND, zombie.getShieldStack());
        }

        zombie.setFoodReserve(data.getFoodStacks(registries));
        zombie.setDiggingTools(data.getDiggingTools(registries));
        zombie.setArrowStack(data.getFirstArrowStack(registries));

        for (EquipmentSlot slot : EquipmentSlot.values()) {
            zombie.setEquipmentDropChance(slot, 0.0f);
        }
    }

    public static void onZombieDeath(MinecraftServer server, ResurrectionSession session, Vec3d at, String ownerName) {
        ServerWorld world = worldFor(server, session);

        CorpseEntity corpse = ModEntities.CORPSE.create(world, net.minecraft.entity.SpawnReason.EVENT);
        if (corpse == null) return;

        corpse.refreshPositionAndAngles(at.x, groundY(world, at), at.z, 0f, 0f);
        corpse.initialize(session.getOwner(), ownerName);
        corpse.setPersistent();

        world.spawnEntity(corpse);

        session.setCorpseUuid(corpse.getUuid());
        session.setPhase(ResurrectionSession.Phase.CORPSE_PRESENT);
        session.setZombieUuid(null);
        ResurrectionState.get(server).markDirty();
        AnkhResurrection.LOGGER.info("[Ankh] Zombie died -> spawned Corpse for {}", ownerName);
    }

    public static boolean resurrect(MinecraftServer server, ResurrectionSession session, ServerPlayerEntity ankhUser) {
        ServerPlayerEntity owner = server.getPlayerManager().getPlayer(session.getOwner());
        if (owner == null) {
            AnkhResurrection.LOGGER.warn("[Ankh] resurrect aborted: owner offline");
            return false;
        }

        session.setWaiting(false);
        consumeOneAnkh(ankhUser);
        despawn(server, session.getZombieUuid());
        despawn(server, session.getCorpseUuid());
        removeDeathLamp(server, session);

        if (session.isSingleplayer()) {
            session.getStoredData().addOnto(owner);
            if (session.isAnkhTaken()) removeOneAnkh(owner);
            ModNetworking.sendAnkhResurrectVfx(owner);
            ModNetworking.clearTimer(owner);
            ResurrectionState.get(server).remove(session.getOwner());
            return true;
        }

        session.setPendingResurrect(true);
        prepareResurrectSpawn(server, session, owner, ankhUser);

        owner.changeGameMode(GameMode.SURVIVAL);
        owner.setInvulnerable(false);
        owner.getInventory().clear();
        for (net.minecraft.entity.EquipmentSlot slot : net.minecraft.entity.EquipmentSlot.values()) {
            if (!owner.getEquippedStack(slot).isEmpty()) {
                owner.equipStack(slot, net.minecraft.item.ItemStack.EMPTY);
            }
        }
        com.ankh.compat.AccessoriesCompat.clear(owner);
        net.minecraft.world.GameRules rules = server.getGameRules();
        boolean showDeaths = rules.getBoolean(net.minecraft.world.GameRules.SHOW_DEATH_MESSAGES);
        rules.get(net.minecraft.world.GameRules.SHOW_DEATH_MESSAGES).set(false, server);
        owner.setHealth(owner.getMaxHealth());
        ServerWorld ownerWorld = (ServerWorld) owner.getEntityWorld();
        owner.damage(ownerWorld, owner.getDamageSources().genericKill(), Float.MAX_VALUE);
        rules.get(net.minecraft.world.GameRules.SHOW_DEATH_MESSAGES).set(showDeaths, server);

        ServerPlayerEntity newOwner = server.getPlayerManager()
                .respawnPlayer(owner, false, Entity.RemovalReason.KILLED);
        newOwner.networkHandler.player = newOwner;
        return true;
    }

    public static void prepareResurrectSpawn(MinecraftServer server, ResurrectionSession session,
                                             ServerPlayerEntity owner, ServerPlayerEntity ankhUser) {
        ServerWorld world = (ServerWorld) ankhUser.getEntityWorld();
        session.stashRespawn(owner.getRespawn());
        owner.setSpawnPoint(makeRespawn(world.getRegistryKey(), ankhUser.getBlockPos(), ankhUser.getYaw()), false);
    }

    public static void finalizeResurrect(MinecraftServer server, ResurrectionSession session,
                                         ServerPlayerEntity player) {
        session.getStoredData().restoreOnto(player);
        if (session.isAnkhTaken()) removeOneAnkh(player);
        player.clearStatusEffects();
        player.setFireTicks(0);
        player.setFrozenTicks(0);
        player.setAir(player.getMaxAir());
        player.fallDistance = 0.0f;
        player.extinguish();
        com.ankh.config.AnkhConfig cfg = com.ankh.config.AnkhConfig.get();
        player.setHealth(player.getMaxHealth());
        if (cfg.resurrectionAbsorptionTicks() > 0) {
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION,
                    cfg.resurrectionAbsorptionTicks(), 4, false, false, true));
            player.setAbsorptionAmount(20.0f);
        }
        GameMode previous = parseGameMode(session.getPreviousGameMode());
        player.changeGameMode(previous);
        player.setInvulnerable(false);
        if (previous != GameMode.CREATIVE) {
            player.getAbilities().allowFlying = false;
            player.getAbilities().flying = false;
        }
        player.sendAbilitiesUpdate();
        if (session.isSpawnStashed()) {
            player.setSpawnPoint(session.getStashedRespawn(), false);
            session.clearStashSpawn();
        }
        ModNetworking.sendAnkhResurrectVfx(player);
        ModNetworking.clearTimer(player);
        session.setPendingResurrect(false);
        session.setWaiting(false);
        ResurrectionState.get(server).remove(session.getOwner());
        AnkhResurrection.LOGGER.info("[Ankh] {} resurrected onto the corpse.", player.getName().getString());
    }

    private static void consumeOneAnkh(ServerPlayerEntity user) {
        if (user.getMainHandStack().isOf(ModItems.ANKH)) {
            user.getMainHandStack().decrement(1);
        } else if (user.getOffHandStack().isOf(ModItems.ANKH)) {
            user.getOffHandStack().decrement(1);
        } else {

            for (int i = 0; i < user.getInventory().size(); i++) {
                ItemStack s = user.getInventory().getStack(i);
                if (s.isOf(ModItems.ANKH)) {
                    s.decrement(1);
                    break;
                }
            }
        }
    }

    public static void cleanup(MinecraftServer server, ResurrectionSession session) {
        despawn(server, session.getZombieUuid());
        despawn(server, session.getCorpseUuid());
        removeDeathLamp(server, session);

        ServerPlayerEntity owner = server.getPlayerManager().getPlayer(session.getOwner());
        if (owner != null && session.isWaiting()) {
            GameMode previous = parseGameMode(session.getPreviousGameMode());
            owner.changeGameMode(previous);
            ModNetworking.clearTimer(owner);
        } else if (owner != null) {
            ModNetworking.clearTimer(owner);
        }

        ResurrectionState.get(server).remove(session.getOwner());
    }

    private static void removeDeathLamp(MinecraftServer server, ResurrectionSession session) {
        try {
            ServerWorld w = worldFor(server, session);
            BlockPos dp = session.getDeathPos();
            if (w != null && dp != null) {
                net.minecraft.util.math.Box area = new net.minecraft.util.math.Box(
                        dp.getX() - 2, dp.getY() - 64, dp.getZ() - 2,
                        dp.getX() + 3, dp.getY() + 6, dp.getZ() + 3);
                for (com.ankh.entity.LampEntity lamp :
                        w.getEntitiesByClass(com.ankh.entity.LampEntity.class, area, e -> true)) {
                    BlockPos lightPos = lamp.getBlockPos().up(3);
                    if (w.getBlockState(lightPos).isOf(net.minecraft.block.Blocks.LIGHT)) {
                        w.setBlockState(lightPos, net.minecraft.block.Blocks.AIR.getDefaultState());
                    }
                    lamp.discard();
                }
            }
        } catch (Exception e) {
            AnkhResurrection.LOGGER.error("[Ankh] Failed to remove death lamp", e);
        }
    }

    private static void removeOneAnkh(ServerPlayerEntity player) {
        var inv = player.getInventory();
        for (int i = 0; i < inv.getMainStacks().size(); i++) {
            net.minecraft.item.ItemStack s = inv.getStack(i);
            if (s.getItem() == com.ankh.registry.ModItems.ANKH) {
                s.decrement(1);
                player.currentScreenHandler.sendContentUpdates();
                return;
            }
        }
    }

    public static void despawn(MinecraftServer server, UUID uuid) {
        Entity e = findEntity(server, uuid);
        if (e != null) {
            e.discard();
        }
    }

    public static GameMode parseGameMode(String id) {
        GameMode mode = GameMode.byId(id, GameMode.SURVIVAL);
        return mode == GameMode.SPECTATOR ? GameMode.SURVIVAL : mode;
    }

    public static void prepareObserverSpawn(MinecraftServer server, ResurrectionSession session,
                                            ServerPlayerEntity player) {
        ServerWorld deathWorld = worldFor(server, session);
        session.stashRespawn(player.getRespawn());
        player.setSpawnPoint(makeRespawn(deathWorld.getRegistryKey(), session.getGroundedPos(), 0.0f), false);
    }

    public static void enterWaitingState(MinecraftServer server, ResurrectionSession session, ServerPlayerEntity player) {
        applyObserverMode(player);
        if (session.isSpawnStashed()) {
            player.setSpawnPoint(session.getStashedRespawn(), false);
            session.clearStashSpawn();
        }
    }

    private static net.minecraft.server.network.ServerPlayerEntity.Respawn makeRespawn(
            net.minecraft.registry.RegistryKey<net.minecraft.world.World> dim, BlockPos pos, float yaw) {
        return new net.minecraft.server.network.ServerPlayerEntity.Respawn(
                net.minecraft.world.WorldProperties.SpawnPoint.create(dim, pos, yaw, 0.0f), true);
    }

    public static void applyObserverMode(ServerPlayerEntity player) {
        player.changeGameMode(GameMode.SPECTATOR);
        player.setInvulnerable(true);
    }

    public static void exitWaitingState(ServerPlayerEntity player, ResurrectionSession session) {
        GameMode previous = parseGameMode(session.getPreviousGameMode());
        player.changeGameMode(previous);
        player.setInvulnerable(false);
        if (previous != GameMode.CREATIVE) {
            player.getAbilities().allowFlying = false;
            player.getAbilities().flying = false;
        }
        player.sendAbilitiesUpdate();
        session.setWaiting(false);
    }


    private static double groundY(ServerWorld world, net.minecraft.util.math.Vec3d at) {
        net.minecraft.util.math.BlockPos.Mutable pos = new net.minecraft.util.math.BlockPos.Mutable(
                net.minecraft.util.math.MathHelper.floor(at.x), net.minecraft.util.math.MathHelper.floor(at.y), net.minecraft.util.math.MathHelper.floor(at.z));
        int minY = world.getBottomY();
        for (int i = 0; i <= 32 && pos.getY() >= minY; i++, pos.move(0, -1, 0)) {
            net.minecraft.block.BlockState state = world.getBlockState(pos);
            net.minecraft.util.shape.VoxelShape shape = state.getCollisionShape(world, pos);
            if (!shape.isEmpty()) {
                double top = pos.getY() + shape.getMax(net.minecraft.util.math.Direction.Axis.Y);
                if (top <= at.y + 0.01) {
                    return top;
                }
            }
        }
        return at.y;
    }
}
