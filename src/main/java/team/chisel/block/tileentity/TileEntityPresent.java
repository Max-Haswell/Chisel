package team.chisel.block.tileentity;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S35PacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import team.chisel.init.ChiselBlocks;
import team.chisel.network.PacketHandler;
import team.chisel.network.message.MessagePresentConnect;

public class TileEntityPresent extends TileEntity implements IInventory, IDoubleChest {

    private TileEntityPresent connection = null;
    // If cachedDir is non-null, but connection is null, this present must be
    // connected to an unloaded present. This is handled appropriately.
    private ForgeDirection cachedDir = null;
    private boolean isParent;
    private final ItemStack[] inventory = new ItemStack[27];
    private int rotation;
    private boolean autoSearch = true;

    @Override
    public void updateEntity() {
        if (!isConnected() && autoSearch && worldObj != null /* ugh */) {
            if (cachedDir != null) {
                connectTo(cachedDir);
            } else if (!worldObj.isRemote) {
                findConnections();
            }
            autoSearch = false;
        }
    }

    public boolean isConnected() {
        return connection != null;
    }

    private boolean connectTo(TileEntityPresent present, ForgeDirection dir) {
        int dx = present.xCoord - xCoord;
        int dy = present.yCoord - yCoord;
        int dz = present.zCoord - zCoord;

        if (present.getBlockMetadata() == getBlockMetadata() && !present.isConnected()
            && (present.cachedDir == null || present.cachedDir == dir.getOpposite())
            // Exactly one axis apart. Summing the deltas (as this used to) also accepted diagonals, where two of them
            // cancel each other out.
            && Math.abs(dx) + Math.abs(dy) + Math.abs(dz) == 1) {
            connection = present;
            connection.connection = this;
            connection.cachedDir = dir.getOpposite();
            connection.markDirty();
            cachedDir = dir;
            isParent = !present.isParent;
            markDirty();
            // Only the server owns this state, the client must never answer with a packet of its own
            if (!worldObj.isRemote) {
                PacketHandler.sendToNearby(new MessagePresentConnect(this, dir, true), worldObj, xCoord, yCoord, zCoord);
            }
            return true;
        }
        return false;
    }

    public boolean connectTo(ForgeDirection dir) {
        int x = xCoord + dir.offsetX, y = yCoord + dir.offsetY, z = zCoord + dir.offsetZ;
        TileEntity te = getTileSafe(x, y, z);
        if (te instanceof TileEntityPresent) {
            return connectTo((TileEntityPresent) te, dir);
        }
        return !exists(x, y, z);
    }

    /**
     * @param preserveDir If true, this is only a virtual disconnect, meaning the other chest still exists, but is still
     *                    loaded, so maintain a cachedDir for reconnection upon chunk load.
     */
    public void disconnect(boolean preserveDir) {
        if (isConnected()) {
            if (!preserveDir) {
                this.connection.cachedDir = null;
                this.cachedDir = null;
            }
            this.connection.connection = null;
            this.connection.markDirty();
            this.connection = null;
            this.markDirty();
            // Same as above: the client only applies the state it receives, it never sends one
            if (!worldObj.isRemote) {
                PacketHandler.sendToNearby(
                    new MessagePresentConnect(this, ForgeDirection.UNKNOWN, false, preserveDir),
                    worldObj,
                    xCoord,
                    yCoord,
                    zCoord);
            }
        }
    }

    public TileEntityPresent getConnection() {
        return connection;
    }

    public ForgeDirection getConnectionDir() {
        return cachedDir == null ? ForgeDirection.UNKNOWN : cachedDir;
    }

    public boolean isParent() {
        return isParent || !isConnected();
    }

    public int getRotation() {
        return rotation;
    }

    public void setRotation(int rot) {
        this.rotation = rot;
    }

    public void findConnections() {
        if (!isConnected()) {
            if (cachedDir != null) {
                if (connectTo(cachedDir)) {
                    return;
                }
            }
            for (ForgeDirection dir : ForgeDirection.VALID_DIRECTIONS) {
                if (dir != ForgeDirection.UP && dir != ForgeDirection.DOWN) {
                    if (connectTo(dir)) {
                        return;
                    }
                }
            }
        }
    }

    public TileEntityPresent getParent() {
        return isParent || connection == null ? this : connection;
    }

    @Override
    public AxisAlignedBB getRenderBoundingBox() {
        return ChiselBlocks.present.getBoundingBox(this);
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        NBTTagList nbttaglist = new NBTTagList();

        for (int i = 0; i < getTrueSizeInventory(); ++i) {
            if (inventory[i] != null) {
                NBTTagCompound nbttagcompound1 = new NBTTagCompound();
                nbttagcompound1.setByte("Slot", (byte) i);
                inventory[i].writeToNBT(nbttagcompound1);
                nbttaglist.appendTag(nbttagcompound1);
            }
        }

        tag.setTag("Items", nbttaglist);
        tag.setBoolean("isParent", isParent);
        tag.setInteger("rotation", rotation);
        if (cachedDir != null) {
            tag.setInteger("conDir", cachedDir.ordinal());
        }
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        NBTTagList nbttaglist = tag.getTagList("Items", 10);

        for (int i = 0; i < nbttaglist.tagCount(); ++i) {
            NBTTagCompound nbttagcompound1 = nbttaglist.getCompoundTagAt(i);
            int j = nbttagcompound1.getByte("Slot") & 255;

            if (j >= 0 && j < getTrueSizeInventory()) {
                inventory[j] = ItemStack.loadItemStackFromNBT(nbttagcompound1);
            }
        }

        this.isParent = tag.getBoolean("isParent");

        this.rotation = tag.getInteger("rotation");
        if (tag.hasKey("conDir")) {
            // getOrientation never throws for an unknown value, unlike ForgeDirection.values()[i] on foreign or
            // corrupted NBT. UNKNOWN means "not connected", which is what a null cachedDir represents.
            ForgeDirection dir = ForgeDirection.getOrientation(tag.getInteger("conDir"));
            cachedDir = dir == ForgeDirection.UNKNOWN ? null : dir;
        }
        autoSearch = true;
    }

    @Override
    public Packet getDescriptionPacket() {
        NBTTagCompound tag = new NBTTagCompound();
        writeToNBT(tag);
        return new S35PacketUpdateTileEntity(xCoord, yCoord, zCoord, 1, tag);
    }

    @Override
    public void onDataPacket(NetworkManager net, S35PacketUpdateTileEntity packet) {
        readFromNBT(packet.func_148857_g());
    }

    @Override
    public boolean shouldRefresh(Block oldBlock, Block newBlock, int oldMeta, int newMeta, World world, int x, int y,
        int z) {
        // prevent losing TE data when in-world chiseling
        return oldBlock != newBlock;
    }

    @Override
    public void invalidate() {
        super.invalidate();
        if (isConnected()) {
            disconnect(false);
        }
    }

    @Override
    public void onChunkUnload() {
        super.onChunkUnload();
        if (isConnected()) {
            disconnect(true);
        }
    }

    /**
     * Maps a gui slot index onto the slot of the inventory array that backs it.
     *
     * @return The backing slot, or {@code -1} if the index is outside of the inventory. The latter happens when a
     *         double present loses one half while a gui is still open: the size shrinks from 54 to 27 and the upper
     *         indices have to be rejected instead of being wrapped onto the lower half, which would alias two gui
     *         slots onto the same items (and duplicate whatever is moved between them).
     */
    private int getAdjustedSlot(int slot) {
        int size = getSizeInventory();
        if (slot < 0 || slot >= size) {
            return -1;
        }

        if (isConnected() && !isParent) {
            slot = (slot + getTrueSizeInventory()) % size;
        }
        return slot;
    }

    private TileEntity getTileSafe(int x, int y, int z) {
        if (exists(x, y, z)) {
            return worldObj.getTileEntity(x, y, z);
        }
        return null;
    }

    // private Block getBlockSafe(int x, int y, int z) {
    // if (exists(x, y, z)) {
    // return worldObj.getBlock(x, y, z);
    // }
    // return null;
    // }
    //
    // private int getMetaSafe(int x, int y, int z) {
    // if (exists(x, y, z)) {
    // return worldObj.getBlockMetadata(x, y, z);
    // }
    // return 0;
    // }
    //
    private boolean exists(int x, int y, int z) {
        return worldObj.blockExists(x, y, z);
    }

    /* IInventory */

    @Override
    public int getSizeInventory() {
        return isConnected() ? getTrueSizeInventory() + connection.getTrueSizeInventory() : getTrueSizeInventory();
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        slot = getAdjustedSlot(slot);
        if (slot < 0) {
            return null;
        }

        if (slot >= getTrueSizeInventory()) {
            return isConnected() ? connection.inventory[slot % getTrueSizeInventory()] : null;
        } else {
            return inventory[slot];
        }
    }

    @Override
    public ItemStack decrStackSize(int slot, int amount) {
        slot = getAdjustedSlot(slot);
        if (slot < 0 || amount <= 0) {
            return null;
        }

        ItemStack[] inv = inventory;
        if (isConnected() && slot >= getTrueSizeInventory()) {
            inv = connection.inventory;
            slot %= getTrueSizeInventory();
            connection.markDirty();
        }

        if (inv[slot] != null) {
            ItemStack itemstack;

            if (inv[slot].stackSize <= amount) {
                itemstack = inv[slot];
                inv[slot] = null;
                this.markDirty();
                return itemstack;
            } else {
                itemstack = inv[slot].splitStack(amount);

                if (inv[slot].stackSize == 0) {
                    inv[slot] = null;
                }

                this.markDirty();
                return itemstack;
            }
        } else {
            return null;
        }
    }

    @Override
    public ItemStack getStackInSlotOnClosing(int slot) {
        // The contract of this method is "take the stack and leave the slot empty", returning the live stack without
        // clearing it hands out a second reference to the same items
        int adjusted = getAdjustedSlot(slot);
        if (adjusted < 0) {
            return null;
        }

        ItemStack stack = getStackInSlot(slot);
        setInventorySlotContents(slot, null);
        return stack;
    }

    @Override
    public void setInventorySlotContents(int slot, ItemStack stack) {
        slot = getAdjustedSlot(slot);
        if (slot < 0) {
            return;
        }

        if (slot < getTrueSizeInventory()) {
            inventory[slot] = stack;
        } else if (isConnected()) {
            connection.inventory[slot % getTrueSizeInventory()] = stack;
            connection.markDirty();
        }
    }

    @Override
    public String getInventoryName() {
        return "chisel.present";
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
    public boolean isUseableByPlayer(EntityPlayer player) {
        return player != null && worldObj != null
            && player.getDistanceSq(xCoord + 0.5D, yCoord + 0.5D, zCoord + 0.5D) <= 64.0D;
    }

    @Override
    public void openInventory() {
        ;
    }

    @Override
    public void closeInventory() {
        ;
    }

    @Override
    public boolean isItemValidForSlot(int p_94041_1_, ItemStack p_94041_2_) {
        return true;
    }

    /* IDoubleChest */

    @Override
    public int getTrueSizeInventory() {
        return inventory.length;
    }

    @Override
    public ItemStack getTrueStackInSlot(int slot) {
        return inventory[slot % getTrueSizeInventory()];
    }

    @Override
    public void putStackInTrueSlot(int slot, ItemStack stack) {
        inventory[slot % getTrueSizeInventory()] = stack;
    }
}
