package com.ankh.screen;

import com.ankh.registry.ModItems;
import com.ankh.session.ResurrectionSession;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;

public class CorpseAnkhScreenHandler extends ScreenHandler {

    private final Inventory ankhInv;
    private final ResurrectionSession session;

    public CorpseAnkhScreenHandler(int syncId, PlayerInventory playerInv) {
        this(syncId, playerInv, new SimpleInventory(1), null);
    }

    public CorpseAnkhScreenHandler(int syncId, PlayerInventory playerInv, Inventory ankhInv,
                                   ResurrectionSession session) {
        super(com.ankh.registry.ModScreenHandlers.CORPSE_ANKH, syncId);
        checkSize(ankhInv, 1);
        this.ankhInv = ankhInv;
        this.session = session;
        ankhInv.onOpen(playerInv.player);

        this.addSlot(new Slot(ankhInv, 0, 80, 20) {
            @Override
            public boolean canInsert(ItemStack stack) {
                return false;
            }

            @Override
            public void onTakeItem(PlayerEntity player, ItemStack stack) {
                super.onTakeItem(player, stack);
                if (session != null) session.setAnkhTaken(true);
            }
        });

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInv, col + row * 9 + 9, 8 + col * 18, 51 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInv, col, 8 + col * 18, 109));
        }
    }

    public static SimpleInventory makeAnkhInventory() {
        SimpleInventory inv = new SimpleInventory(1);
        inv.setStack(0, new ItemStack(ModItems.ANKH, 1));
        return inv;
    }

    @Override
    public ItemStack quickMove(PlayerEntity player, int index) {
        ItemStack result = ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        if (slot != null && slot.hasStack()) {
            ItemStack stackInSlot = slot.getStack();
            result = stackInSlot.copy();
            if (index == 0) {
                if (!this.insertItem(stackInSlot, 1, this.slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
                slot.onTakeItem(player, stackInSlot);
            } else {
                return ItemStack.EMPTY;
            }
            if (stackInSlot.isEmpty()) {
                slot.setStack(ItemStack.EMPTY);
            } else {
                slot.markDirty();
            }
        }
        return result;
    }

    @Override
    public boolean canUse(PlayerEntity player) {
        return this.ankhInv.canPlayerUse(player);
    }

    @Override
    public void onClosed(PlayerEntity player) {
        super.onClosed(player);
        this.ankhInv.onClose(player);
    }
}
