package team.chisel.network.message;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import team.chisel.inventory.ContainerChisel;
import team.chisel.network.PacketHandler;

public class MessageScrollUpdate implements IMessage {

    private int currentScroll;

    public MessageScrollUpdate() {}

    public MessageScrollUpdate(int scroll) {
        currentScroll = scroll;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        currentScroll = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(currentScroll);
    }

    public static class Handler implements IMessageHandler<MessageScrollUpdate, IMessage> {

        @Override
        public IMessage onMessage(final MessageScrollUpdate message, MessageContext ctx) {
            final EntityPlayer player = ctx.getServerHandler().playerEntity;
            if (player == null) {
                return null;
            }

            PacketHandler.scheduleServerTask(new Runnable() {

                @Override
                public void run() {
                    Container container = player.openContainer;
                    if (container instanceof ContainerChisel) {
                        // The value is clamped to the actual amount of variations inside the inventory
                        ((ContainerChisel) container).inventory.setCurrentScroll(message.currentScroll);
                    }
                }
            });

            return null;
        }
    }
}
