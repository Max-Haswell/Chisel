package team.chisel.inventory;

import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemTool;

import com.cricketcraft.chisel.api.IChiselItem;

import team.chisel.item.chisel.ItemChisel;
import team.chisel.utils.General;

public class InventoryChiselSelection implements IInventory {

    ItemStack chisel;
    public final static int normalSlots = 60;
    ContainerChisel container;
    ItemStack[] inventory;
    private int currentScroll = 0;
    private int maxScroll = 0;

    public InventoryChiselSelection(ItemStack c) {
        super();

        inventory = new ItemStack[normalSlots + 1];
        chisel = c;
    }

    public void setCurrentScroll(int currentScroll) {
        // The scroll offset can arrive over the network, so it has to be clamped before it is used as a list index
        if (maxScroll > 0) {
            currentScroll = Math.max(0, Math.min(currentScroll, maxScroll));
        } else {
            currentScroll = Math.max(0, currentScroll);
        }

        if (this.currentScroll != currentScroll) {
            this.currentScroll = currentScroll;
            updateItems();
        }
    }

    public int getCurrentScroll() {
        return currentScroll;
    }

    public int getMaxScroll() {
        return maxScroll;
    }

    public void onInventoryUpdate(int slot) {

    }

    @Override
    public int getSizeInventory() {
        return normalSlots + 1;
    }

    @Override
    public ItemStack getStackInSlot(int var1) {
        return inventory[var1];
    }

    public void updateInventoryState(int slot) {
        onInventoryUpdate(slot);
    }

    @Override
    public ItemStack decrStackSize(int slot, int amount) {
        if (this.inventory[slot] != null) {
            ItemStack stack;
            if (this.inventory[slot].stackSize <= amount) {
                stack = this.inventory[slot];
                this.inventory[slot] = null;
                updateInventoryState(slot);
                return stack;
            } else {
                stack = this.inventory[slot].splitStack(amount);

                if (this.inventory[slot].stackSize == 0) this.inventory[slot] = null;

                updateInventoryState(slot);

                return stack;
            }
        } else return null;
    }

    @Override
    public String getInventoryName() {
        return "container.chisel";
    }

    @Override
    public boolean hasCustomInventoryName() {
        return false;
    }

    @Override
    public int getInventoryStackLimit() {
        return 64;
    }

    @Override
    public void markDirty() {

    }

    @Override
    public boolean isUseableByPlayer(EntityPlayer entityplayer) {
        return true;
    }

    public void clearItems() {
        for (int i = 0; i < normalSlots; i++) {
            inventory[i] = null;
        }
        maxScroll = 0;
    }

    public ItemStack getStackInSpecialSlot() {
        return inventory[normalSlots];
    }

    public void updateItems() {
        ItemStack chiseledItem = inventory[normalSlots];
        clearItems();

        if (chiseledItem == null) {
            container.onChiselSlotChanged();
            return;
        }

        Item item = chiseledItem.getItem();
        if (item == null) return;

        if (Block.getBlockFromItem(item) == null) return;

        if (chisel == null || !(chisel.getItem() instanceof IChiselItem)) return;

        if (!((IChiselItem) chisel.getItem())
            .canChisel(container.playerInventory.player.worldObj, chisel, General.getVariation(chiseledItem))) return;

        List<ItemStack> list = container.carving.getItemsForChiseling(chiseledItem);
        maxScroll = list.size();

        // The index has to advance on every iteration, otherwise a single variation without a registered block name
        // keeps the loop spinning forever and freezes the game thread
        int activeVariations = 0;
        int index = Math.max(0, currentScroll);
        while (activeVariations < normalSlots && index < list.size()) {
            ItemStack stack = list.get(index++);
            if (stack == null || stack.getItem() == null) {
                continue;
            }

            Block block = Block.getBlockFromItem(stack.getItem());
            if (block != null && Block.blockRegistry.getNameForObject(block) != null) {
                inventory[activeVariations] = stack;
                activeVariations++;
            }
        }

        container.onChiselSlotChanged();
    }

    @Override
    public ItemStack getStackInSlotOnClosing(int slot) {
        ItemStack stack = getStackInSlot(slot);

        if (stack == null) return null;
        inventory[slot] = null;

        updateInventoryState(slot);
        return stack;
    }

    @Override
    public void setInventorySlotContents(int slot, ItemStack stack) {
        // we do not want external chisel variant updates
        if (slot == normalSlots) {
            inventory[slot] = stack;
            updateInventoryState(slot);
        }
    }

    @Override
    public void openInventory() {}

    @Override
    public void closeInventory() {}

    @Override
    public boolean isItemValidForSlot(int i, ItemStack stack) {
        // Slots are queried with a null stack by automation and by the container itself, and the very first check used
        // to dereference it
        if (stack == null) {
            return false;
        }

        // Really didn't think people would chisel a shovel
        if (stack.getItem() instanceof ItemTool) {
            return false;
        }

        return !(stack.getItem() instanceof ItemChisel) && i == normalSlots;
    }
}
