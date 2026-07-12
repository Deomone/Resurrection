package com.ankh.session;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;

import java.util.UUID;

public final class ResurrectionSession {

    public static final int TOTAL_TICKS = 20 * 60 * 20;

    public enum Phase {

        ZOMBIE_ALIVE,

        CORPSE_PRESENT
    }

    private final UUID owner;
    private final boolean singleplayer;

    private final String dimensionId;
    private final BlockPos deathPos;

    private Phase phase = Phase.ZOMBIE_ALIVE;
    private int ticksRemaining = TOTAL_TICKS;

    private UUID zombieUuid;
    private UUID corpseUuid;

    private final StoredPlayerData storedData;

    private int preservedAnkhCount = 0;

    private boolean ankhReturned = false;

    private boolean hadAnkh = false;
    private boolean ankhTaken = false;

    private boolean waiting = false;
    private String previousGameMode = "survival";

    private BlockPos groundedPos;
    private transient net.minecraft.server.network.ServerPlayerEntity.Respawn stashedRespawn;
    private transient boolean spawnStashed;
    private transient boolean pendingResurrect = false;

    public ResurrectionSession(UUID owner, boolean singleplayer, String dimensionId,
                               BlockPos deathPos, StoredPlayerData storedData) {
        this.owner = owner;
        this.singleplayer = singleplayer;
        this.dimensionId = dimensionId;
        this.deathPos = deathPos.toImmutable();
        this.storedData = storedData;
    }

    public UUID getOwner() { return owner; }
    public boolean isSingleplayer() { return singleplayer; }
    public String getDimensionId() { return dimensionId; }
    public BlockPos getDeathPos() { return deathPos; }
    public Phase getPhase() { return phase; }
    public int getTicksRemaining() { return ticksRemaining; }
    public UUID getZombieUuid() { return zombieUuid; }
    public UUID getCorpseUuid() { return corpseUuid; }
    public StoredPlayerData getStoredData() { return storedData; }
    public int getPreservedAnkhCount() { return preservedAnkhCount; }
    public boolean isAnkhReturned() { return ankhReturned; }
    public boolean isWaiting() { return waiting; }
    public String getPreviousGameMode() { return previousGameMode; }

    public void setPhase(Phase phase) { this.phase = phase; }
    public void setZombieUuid(UUID uuid) { this.zombieUuid = uuid; }
    public void setCorpseUuid(UUID uuid) { this.corpseUuid = uuid; }
    public void setPreservedAnkhCount(int count) { this.preservedAnkhCount = count; }
    public void setAnkhReturned(boolean returned) { this.ankhReturned = returned; }
    public boolean hadAnkh() { return hadAnkh; }
    public void setHadAnkh(boolean v) { this.hadAnkh = v; }
    public boolean isAnkhTaken() { return ankhTaken; }
    public void setAnkhTaken(boolean v) { this.ankhTaken = v; }
    public void setWaiting(boolean waiting) { this.waiting = waiting; }
    public void setPreviousGameMode(String mode) { this.previousGameMode = mode; }

    public boolean isPendingResurrect() { return pendingResurrect; }
    public void setPendingResurrect(boolean v) { this.pendingResurrect = v; }
    public BlockPos getGroundedPos() { return groundedPos != null ? groundedPos : deathPos; }
    public void setGroundedPos(BlockPos pos) { this.groundedPos = pos == null ? null : pos.toImmutable(); }
    public void stashRespawn(net.minecraft.server.network.ServerPlayerEntity.Respawn respawn) {
        this.stashedRespawn = respawn; this.spawnStashed = true;
    }
    public boolean isSpawnStashed() { return spawnStashed; }
    public net.minecraft.server.network.ServerPlayerEntity.Respawn getStashedRespawn() { return stashedRespawn; }
    public void clearStashSpawn() { this.spawnStashed = false; this.stashedRespawn = null; }

    public boolean tickAndCheckExpired() {
        if (ticksRemaining > 0) {
            ticksRemaining--;
        }
        return ticksRemaining <= 0;
    }

    public int getSecondsRemaining() {
        return Math.max(0, ticksRemaining / 20);
    }

    public NbtCompound toNbt() {
        NbtCompound nbt = new NbtCompound();
        nbt.putString("Owner", owner.toString());
        nbt.putBoolean("Singleplayer", singleplayer);
        nbt.putString("Dimension", dimensionId);
        nbt.putInt("DeathX", deathPos.getX());
        nbt.putInt("DeathY", deathPos.getY());
        nbt.putInt("DeathZ", deathPos.getZ());
        nbt.putString("Phase", phase.name());
        nbt.putInt("TicksRemaining", ticksRemaining);
        nbt.putInt("PreservedAnkh", preservedAnkhCount);
        nbt.putBoolean("AnkhReturned", ankhReturned);
        nbt.putBoolean("HadAnkh", hadAnkh);
        nbt.putBoolean("AnkhTaken", ankhTaken);
        nbt.putBoolean("Waiting", waiting);
        nbt.putString("PrevGameMode", previousGameMode);
        if (groundedPos != null) {
            nbt.putInt("GroundX", groundedPos.getX());
            nbt.putInt("GroundY", groundedPos.getY());
            nbt.putInt("GroundZ", groundedPos.getZ());
        }
        if (zombieUuid != null) nbt.putString("Zombie", zombieUuid.toString());
        if (corpseUuid != null) nbt.putString("Corpse", corpseUuid.toString());
        nbt.put("Data", storedData.toNbt());
        return nbt;
    }

    public static ResurrectionSession fromNbt(NbtCompound nbt) {
        UUID owner = UUID.fromString(nbt.getString("Owner", ""));
        boolean sp = nbt.getBoolean("Singleplayer", false);
        String dim = nbt.getString("Dimension", "minecraft:overworld");
        BlockPos pos = new BlockPos(nbt.getInt("DeathX", 0), nbt.getInt("DeathY", 0), nbt.getInt("DeathZ", 0));
        StoredPlayerData data = StoredPlayerData.fromNbt(nbt.getCompoundOrEmpty("Data"));

        ResurrectionSession session = new ResurrectionSession(owner, sp, dim, pos, data);
        session.phase = Phase.valueOf(nbt.getString("Phase", Phase.ZOMBIE_ALIVE.name()));
        session.ticksRemaining = nbt.getInt("TicksRemaining", 0);
        session.preservedAnkhCount = nbt.getInt("PreservedAnkh", 0);
        session.ankhReturned = nbt.getBoolean("AnkhReturned", false);
        session.hadAnkh = nbt.getBoolean("HadAnkh", false);
        session.ankhTaken = nbt.getBoolean("AnkhTaken", false);
        session.waiting = nbt.getBoolean("Waiting", false);
        session.previousGameMode = nbt.getString("PrevGameMode", "survival");
        if (nbt.contains("GroundX")) {
            session.groundedPos = new BlockPos(nbt.getInt("GroundX", 0), nbt.getInt("GroundY", 0), nbt.getInt("GroundZ", 0));
        }
        String z = nbt.getString("Zombie", "");
        if (!z.isEmpty()) session.zombieUuid = UUID.fromString(z);
        String c = nbt.getString("Corpse", "");
        if (!c.isEmpty()) session.corpseUuid = UUID.fromString(c);
        return session;
    }
}
