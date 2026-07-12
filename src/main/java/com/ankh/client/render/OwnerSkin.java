package com.ankh.client.render;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.Identifier;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class OwnerSkin {

    private OwnerSkin() {}

    private static final Map<UUID, SkinTextures> RESOLVED = new ConcurrentHashMap<>();
    private static final Set<UUID> PENDING = ConcurrentHashMap.newKeySet();

    public static SkinTextures resolveSkin(UUID uuid, String name) {
        if (uuid == null) {
            return DefaultSkinHelper.getSkinTextures(UUID.randomUUID());
        }

        MinecraftClient client = MinecraftClient.getInstance();

        if (client.getNetworkHandler() != null) {
            PlayerListEntry entry = client.getNetworkHandler().getPlayerListEntry(uuid);
            if (entry != null) {
                return entry.getSkinTextures();
            }
        }

        SkinTextures resolved = RESOLVED.get(uuid);
        if (resolved != null) {
            return resolved;
        }

        if (PENDING.add(uuid)) {
            GameProfile profile = new GameProfile(uuid, (name == null || name.isEmpty()) ? "Player" : name);
            try {
                client.getSkinProvider().fetchSkinTextures(profile)
                        .thenAccept(opt -> {
                            opt.ifPresent(tex -> RESOLVED.put(uuid, tex));
                            PENDING.remove(uuid);
                        })
                        .exceptionally(t -> {
                            PENDING.remove(uuid);
                            return null;
                        });
            } catch (Exception e) {
                PENDING.remove(uuid);
            }
        }

        return DefaultSkinHelper.getSkinTextures(uuid);
    }

    public static Identifier resolve(UUID uuid, String name) {
        if (uuid == null) {
            return DefaultSkinHelper.getTexture();
        }
        return resolveSkin(uuid, name).body().texturePath();
    }
}
