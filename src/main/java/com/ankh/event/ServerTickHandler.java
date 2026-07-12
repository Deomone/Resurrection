package com.ankh.event;

import com.ankh.AnkhResurrection;
import com.ankh.network.ModNetworking;
import com.ankh.session.ResurrectionManager;
import com.ankh.session.ResurrectionSession;
import com.ankh.session.ResurrectionState;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

public final class ServerTickHandler {

    private ServerTickHandler() {}

    private static final int RESYNC_INTERVAL = 20;

    private static int tickCounter = 0;

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(ServerTickHandler::onEndTick);
    }

    private static void onEndTick(MinecraftServer server) {
        ResurrectionState state = ResurrectionState.get(server);
        if (state.all().isEmpty()) {
            return;
        }

        tickCounter++;
        boolean resync = (tickCounter % RESYNC_INTERVAL) == 0;

        List<ResurrectionSession> snapshot = new ArrayList<>(state.all());
        for (ResurrectionSession session : snapshot) {
            ServerPlayerEntity owner = server.getPlayerManager().getPlayer(session.getOwner());
            boolean ownerInDeathWorld = owner != null && isInDeathDimension(owner, session);

            if (ownerInDeathWorld) {
                boolean expired = session.tickAndCheckExpired();
                if (expired) {
                    handleTimeout(server, session);
                    continue;
                }
            }

            if (owner == null) {
                continue;
            }

            if (ownerInDeathWorld) {
                if (resync) {
                    ModNetworking.sendTimer(owner, session.getSecondsRemaining(), session.isSingleplayer());
                }

                if (!session.isSingleplayer() && session.isWaiting()) {
                    clampObserver(server, session, owner);
                }
            } else if (resync) {

                ModNetworking.clearTimer(owner);
            }
        }

        state.markDirty();
    }

    private static boolean isInDeathDimension(ServerPlayerEntity owner, ResurrectionSession session) {
        return owner.getEntityWorld().getRegistryKey().getValue().toString().equals(session.getDimensionId());
    }

    private static void handleTimeout(MinecraftServer server, ResurrectionSession session) {

        ResurrectionManager.cleanup(server, session);
        AnkhResurrection.LOGGER.info("[Ankh] Session for {} timed out -> cleaned up.",
                session.getOwner());
    }

    private static void clampObserver(MinecraftServer server, ResurrectionSession session,
                                      ServerPlayerEntity owner) {
        double radius = com.ankh.config.AnkhConfig.get().observerRadius;
        BlockPos g = session.getGroundedPos();
        Vec3d center = new Vec3d(g.getX() + 0.5, g.getY(), g.getZ() + 0.5);
        Vec3d pos = owner.getEntityPos();
        double dist = pos.distanceTo(center);
        if (dist <= radius) {
            return;
        }

        ServerWorld world = ResurrectionManager.worldFor(server, session);

        Vec3d dir = pos.subtract(center);
        if (dir.lengthSquared() < 1.0e-4) {
            owner.teleport(world, center.x, center.y, center.z, java.util.Set.of(), owner.getYaw(), owner.getPitch(), false);
            return;
        }
        Vec3d clamped = center.add(dir.normalize().multiply(radius));
        owner.teleport(world, clamped.x, clamped.y, clamped.z, java.util.Set.of(), owner.getYaw(), owner.getPitch(), false);
        owner.setVelocity(Vec3d.ZERO);
    }
}
