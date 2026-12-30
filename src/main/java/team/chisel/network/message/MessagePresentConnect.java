package team.chisel.network.message;

import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import team.chisel.block.tileentity.TileEntityPresent;
import team.chisel.network.PacketHandler;
import team.chisel.network.message.base.MessageCoords;

public class MessagePresentConnect extends MessageCoords {

    private ForgeDirection dir;
    private boolean connect, preserveDir;

    public MessagePresentConnect() {
        super();
    }

    public MessagePresentConnect(TileEntityPresent present, ForgeDirection dir, boolean connecting) {
        this(present, dir, connecting, false);
    }

    public MessagePresentConnect(TileEntityPresent present, ForgeDirection dir, boolean connecting,
        boolean preserveDir) {
        super(present);
        this.dir = dir;
        this.connect = connecting;
        this.preserveDir = preserveDir;
    }

    @Override
    public void toBytes(ByteBuf buf) {
        super.toBytes(buf);
        buf.writeInt(dir == null ? ForgeDirection.UNKNOWN.ordinal() : dir.ordinal());
        buf.writeBoolean(connect);
        buf.writeBoolean(preserveDir);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        super.fromBytes(buf);
        // getOrientation never throws, unlike ForgeDirection.values()[i]
        dir = ForgeDirection.getOrientation(buf.readInt());
        connect = buf.readBoolean();
        preserveDir = buf.readBoolean();
    }

    public static class Handler implements IMessageHandler<MessagePresentConnect, IMessage> {

        @Override
        public IMessage onMessage(final MessagePresentConnect message, final MessageContext ctx) {
            PacketHandler.scheduleClientTask(new Runnable() {

                @Override
                public void run() {
                    TileEntity te = message.getTileEntity(ctx);
                    if (!(te instanceof TileEntityPresent)) {
                        return;
                    }

                    TileEntityPresent present = (TileEntityPresent) te;
                    if (message.connect) {
                        if (message.dir != null && message.dir != ForgeDirection.UNKNOWN) {
                            present.connectTo(message.dir);
                        }
                    } else {
                        present.disconnect(message.preserveDir);
                    }
                }
            });

            return null;
        }
    }

}
