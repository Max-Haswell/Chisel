package team.chisel.network.message;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import team.chisel.Chisel;
import team.chisel.block.tileentity.TileEntityAutoChisel;
import team.chisel.network.PacketHandler;
import team.chisel.network.message.base.MessageCoords;

public class MessageSlotUpdate extends MessageCoords {

    public MessageSlotUpdate() {}

    private int slot;
    private ItemStack stack;

    public MessageSlotUpdate(TileEntity te, int slot, ItemStack stack) {
        super(te);
        this.slot = slot;
        this.stack = stack;
    }

    @Override
    public void toBytes(ByteBuf buf) {
        super.toBytes(buf);
        buf.writeInt(slot);
        ByteBufUtils.writeItemStack(buf, stack);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        super.fromBytes(buf);
        this.slot = buf.readInt();
        this.stack = ByteBufUtils.readItemStack(buf);
    }

    public static class Handler implements IMessageHandler<MessageSlotUpdate, IMessage> {

        @Override
        public IMessage onMessage(final MessageSlotUpdate message, MessageContext ctx) {
            PacketHandler.scheduleClientTask(new Runnable() {

                @Override
                public void run() {
                    World world = Chisel.proxy.getClientWorld();
                    if (world == null) {
                        return;
                    }

                    TileEntity te = world.getTileEntity(message.x, message.y, message.z);
                    // Only the auto chisel ever sends this message. Accepting any inventory allowed the packet to
                    // overwrite slots of unrelated tile entities (chests of other mods) at arbitrary positions.
                    if (!(te instanceof TileEntityAutoChisel)) {
                        return;
                    }

                    IInventory inventory = (IInventory) te;
                    if (message.slot < 0 || message.slot >= inventory.getSizeInventory()) {
                        Chisel.logger.warn(
                            "Ignoring slot update for invalid slot {} (inventory size {})",
                            message.slot,
                            inventory.getSizeInventory());
                        return;
                    }

                    inventory.setInventorySlotContents(message.slot, message.stack);
                }
            });

            return null;
        }
    }

}
