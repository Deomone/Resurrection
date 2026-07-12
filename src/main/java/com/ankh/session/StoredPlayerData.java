package com.ankh.session;

import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtOps;
import net.minecraft.registry.RegistryOps;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.network.ServerPlayerEntity;

public final class StoredPlayerData {

    private static final EquipmentSlot[] EQUIP_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET, EquipmentSlot.OFFHAND
    };

    private NbtList mainList = new NbtList();
    private NbtCompound equipNbt = new NbtCompound();
    private NbtList accessoriesNbt = new NbtList();
    private int experienceLevel;
    private float experienceProgress;
    private int totalExperience;

    private StoredPlayerData() {}

    public static StoredPlayerData capture(PlayerEntity player) {
        StoredPlayerData data = new StoredPlayerData();
        RegistryOps<NbtElement> ops = player.getRegistryManager().getOps(NbtOps.INSTANCE);

        PlayerInventory inv = player.getInventory();
        int mainSize = inv.getMainStacks().size();
        for (int i = 0; i < mainSize; i++) {
            ItemStack stack = inv.getStack(i);
            if (!stack.isEmpty()) {
                NbtCompound entry = new NbtCompound();
                entry.putInt("Slot", i);
                entry.put("Item", encode(ops, stack));
                data.mainList.add(entry);
            }
        }
        for (EquipmentSlot slot : EQUIP_SLOTS) {
            ItemStack stack = player.getEquippedStack(slot);
            if (!stack.isEmpty()) {
                data.equipNbt.put(slot.getName(), encode(ops, stack));
            }
        }

        data.experienceLevel = player.experienceLevel;
        data.experienceProgress = player.experienceProgress;
        data.totalExperience = player.totalExperience;
        return data;
    }

    public void restoreOnto(ServerPlayerEntity player) {
        RegistryWrapper.WrapperLookup registries = player.getRegistryManager();
        PlayerInventory inv = player.getInventory();
        inv.clear();
        for (EquipmentSlot slot : EQUIP_SLOTS) {
            player.equipStack(slot, ItemStack.EMPTY);
        }

        for (int i = 0; i < mainList.size(); i++) {
            NbtCompound entry = mainList.getCompoundOrEmpty(i);
            int slot = entry.getInt("Slot", -1);
            ItemStack stack = decode(registries, entry.getCompoundOrEmpty("Item"));
            if (slot >= 0 && slot < inv.size() && !stack.isEmpty()) {
                inv.setStack(slot, stack);
            }
        }
        for (EquipmentSlot slot : EQUIP_SLOTS) {
            ItemStack stack = getEquipmentStack(registries, slot);
            if (!stack.isEmpty()) {
                player.equipStack(slot, stack);
            }
        }

        player.experienceLevel = experienceLevel;
        player.experienceProgress = experienceProgress;
        player.totalExperience = totalExperience;
        player.setExperienceLevel(experienceLevel);
        com.ankh.compat.AccessoriesCompat.restore(player, accessoriesNbt);
    }

    public void addOnto(ServerPlayerEntity player) {
        RegistryWrapper.WrapperLookup registries = player.getRegistryManager();
        for (int i = 0; i < mainList.size(); i++) {
            ItemStack stack = decode(registries, mainList.getCompoundOrEmpty(i).getCompoundOrEmpty("Item"));
            if (!stack.isEmpty()) {
                player.giveItemStack(stack);
            }
        }
        for (EquipmentSlot slot : EQUIP_SLOTS) {
            ItemStack stack = getEquipmentStack(registries, slot);
            if (!stack.isEmpty()) {
                player.giveItemStack(stack);
            }
        }
        player.addExperience(totalExperience);
        com.ankh.compat.AccessoriesCompat.restore(player, accessoriesNbt);
    }

    public ItemStack getEquipmentStack(RegistryWrapper.WrapperLookup registries, EquipmentSlot slot) {
        NbtCompound item = equipNbt.getCompoundOrEmpty(slot.getName());
        if (item.isEmpty()) {
            return ItemStack.EMPTY;
        }
        return decode(registries, item);
    }

    public ItemStack getMainHandSnapshot(RegistryWrapper.WrapperLookup registries) {
        for (int wanted = 0; wanted <= 8; wanted++) {
            for (int i = 0; i < mainList.size(); i++) {
                NbtCompound entry = mainList.getCompoundOrEmpty(i);
                if (entry.getInt("Slot", -1) == wanted) {
                    ItemStack stack = decode(registries, entry.getCompoundOrEmpty("Item"));
                    if (!stack.isEmpty()) {
                        return stack;
                    }
                }
            }
        }
        return ItemStack.EMPTY;
    }

    public ItemStack getHighestDamageWeapon(RegistryWrapper.WrapperLookup registries) {
        ItemStack best = ItemStack.EMPTY;
        double bestDamage = -1.0;

        for (int i = 0; i < mainList.size(); i++) {
            ItemStack stack = decode(registries, mainList.getCompoundOrEmpty(i).getCompoundOrEmpty("Item"));
            if (stack.isEmpty()) continue;
            double dmg = attackDamageOf(stack);
            if (dmg > bestDamage) {
                bestDamage = dmg;
                best = stack;
            }
        }
        ItemStack off = getEquipmentStack(registries, EquipmentSlot.OFFHAND);
        if (!off.isEmpty() && attackDamageOf(off) > bestDamage) {
            bestDamage = attackDamageOf(off);
            best = off;
        }

        if (bestDamage <= 0.0) {
            ItemStack held = getMainHandSnapshot(registries);
            return held.isEmpty() ? best : held;
        }
        return best;
    }

    public ItemStack getFirstRangedWeapon(RegistryWrapper.WrapperLookup registries) {
        for (int i = 0; i < mainList.size(); i++) {
            ItemStack stack = decode(registries, mainList.getCompoundOrEmpty(i).getCompoundOrEmpty("Item"));
            if (stack.isEmpty()) continue;
            if (stack.getItem() instanceof net.minecraft.item.BowItem
                    || stack.getItem() instanceof net.minecraft.item.CrossbowItem) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    public ItemStack getFirstShield(RegistryWrapper.WrapperLookup registries) {
        ItemStack off = getEquipmentStack(registries, EquipmentSlot.OFFHAND);
        if (!off.isEmpty() && off.contains(net.minecraft.component.DataComponentTypes.BLOCKS_ATTACKS)) {
            return off;
        }
        for (int i = 0; i < mainList.size(); i++) {
            ItemStack stack = decode(registries, mainList.getCompoundOrEmpty(i).getCompoundOrEmpty("Item"));
            if (stack.isEmpty()) continue;
            if (stack.contains(net.minecraft.component.DataComponentTypes.BLOCKS_ATTACKS)) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    public java.util.List<ItemStack> getFoodStacks(RegistryWrapper.WrapperLookup registries) {
        java.util.List<ItemStack> out = new java.util.ArrayList<>();
        for (int i = 0; i < mainList.size(); i++) {
            ItemStack stack = decode(registries, mainList.getCompoundOrEmpty(i).getCompoundOrEmpty("Item"));
            if (stack.isEmpty()) continue;
            if (stack.contains(net.minecraft.component.DataComponentTypes.FOOD)) {
                out.add(stack.copy());
            }
        }
        return out;
    }

    public ItemStack getFirstArrowStack(RegistryWrapper.WrapperLookup registries) {
        ItemStack off = getEquipmentStack(registries, EquipmentSlot.OFFHAND);
        if (!off.isEmpty() && off.getItem() instanceof net.minecraft.item.ArrowItem) {
            return off;
        }
        for (int i = 0; i < mainList.size(); i++) {
            ItemStack stack = decode(registries, mainList.getCompoundOrEmpty(i).getCompoundOrEmpty("Item"));
            if (stack.isEmpty()) continue;
            if (stack.getItem() instanceof net.minecraft.item.ArrowItem) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    public java.util.List<ItemStack> getDiggingTools(RegistryWrapper.WrapperLookup registries) {
        java.util.List<ItemStack> out = new java.util.ArrayList<>();
        for (int i = 0; i < mainList.size(); i++) {
            ItemStack stack = decode(registries, mainList.getCompoundOrEmpty(i).getCompoundOrEmpty("Item"));
            if (stack.isEmpty()) continue;
            if (stack.contains(net.minecraft.component.DataComponentTypes.TOOL)) {
                out.add(stack.copy());
            }
        }
        return out;
    }

    private static double attackDamageOf(ItemStack stack) {
        net.minecraft.component.type.AttributeModifiersComponent comp =
                stack.getOrDefault(net.minecraft.component.DataComponentTypes.ATTRIBUTE_MODIFIERS,
                        net.minecraft.component.type.AttributeModifiersComponent.DEFAULT);
        double[] sum = {0.0};
        comp.applyModifiers(net.minecraft.component.type.AttributeModifierSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.value() == net.minecraft.entity.attribute.EntityAttributes.ATTACK_DAMAGE.value()) {
                sum[0] += modifier.value();
            }
        });
        return sum[0];
    }
    public NbtCompound toNbt() {
        NbtCompound nbt = new NbtCompound();
        nbt.put("Main", mainList);
        nbt.put("Equip", equipNbt);
        nbt.put("Accessories", accessoriesNbt);
        nbt.putInt("XpLevel", experienceLevel);
        nbt.putFloat("XpProgress", experienceProgress);
        nbt.putInt("XpTotal", totalExperience);
        return nbt;
    }

    public static StoredPlayerData fromNbt(NbtCompound nbt) {
        StoredPlayerData data = new StoredPlayerData();
        data.mainList = nbt.getListOrEmpty("Main");
        data.accessoriesNbt = nbt.getListOrEmpty("Accessories");
        data.equipNbt = nbt.getCompoundOrEmpty("Equip");
        data.experienceLevel = nbt.getInt("XpLevel", 0);
        data.experienceProgress = nbt.getFloat("XpProgress", 0.0f);
        data.totalExperience = nbt.getInt("XpTotal", 0);
        return data;
    }

    public int extractItemAndCount(String itemId) {
        int total = 0;
        for (int i = mainList.size() - 1; i >= 0; i--) {
            NbtCompound item = mainList.getCompoundOrEmpty(i).getCompoundOrEmpty("Item");
            if (item.getString("id", "").equals(itemId)) {
                total += Math.max(1, item.getInt("count", 1));
                mainList.remove(i);
            }
        }
        NbtCompound off = equipNbt.getCompoundOrEmpty(EquipmentSlot.OFFHAND.getName());
        if (off.getString("id", "").equals(itemId)) {
            total += Math.max(1, off.getInt("count", 1));
            equipNbt.remove(EquipmentSlot.OFFHAND.getName());
        }
        return total;
    }

    private static NbtElement encode(RegistryOps<NbtElement> ops, ItemStack stack) {
        return ItemStack.CODEC.encodeStart(ops, stack).getOrThrow();
    }

    private static ItemStack decode(RegistryWrapper.WrapperLookup registries, NbtElement element) {
        RegistryOps<NbtElement> ops = registries.getOps(NbtOps.INSTANCE);
        return ItemStack.CODEC.parse(ops, element).result().orElse(ItemStack.EMPTY);
    }
}
