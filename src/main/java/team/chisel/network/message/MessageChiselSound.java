package team.chisel.network.message;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;

import com.cricketcraft.chisel.api.carving.ICarvingVariation;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import team.chisel.Chisel;
import team.chisel.client.GeneralChiselClient;
import team.chisel.item.chisel.ItemChisel;
import team.chisel.network.PacketHandler;
import team.chisel.network.message.base.MessageCoords;

public class MessageChiselSound extends MessageCoords {

    public MessageChiselSound() {
        super();
    }

    private int block;
    private byte meta;
    private boolean breakChisel;

    public MessageChiselSound(int x, int y, int z, ICarvingVariation v, boolean breakChisel) {
        super(x, y, z);
        this.block = Block.getIdFromBlock(v.getBlock());
        this.meta = (byte) v.getBlockMeta();
        this.breakChisel = breakChisel;
    }

    @Override
    public void toBytes(ByteBuf buf) {
        super.toBytes(buf);
        buf.writeInt(block);
        buf.writeByte(meta);
        buf.writeBoolean(breakChisel);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        super.fromBytes(buf);
        block = buf.readInt();
        meta = buf.readByte();
        breakChisel = buf.readBoolean();
    }

    public static class Handler implements IMessageHandler<MessageChiselSound, IMessage> {

        @Override
        public IMessage onMessage(final MessageChiselSound message, MessageContext ctx) {
            PacketHandler.scheduleClientTask(new Runnable() {

                @Override
                public void run() {
                    // Spawning particles and sounds must happen on the client thread
                    Block block = Block.getBlockById(message.block);
                    String sound = block == null ? null
                        : ItemChisel.carving.getVariationSound(block, message.meta);
                    GeneralChiselClient.spawnChiselEffect(message.x, message.y, message.z, sound);

                    if (message.breakChisel) {
                        EntityPlayer player = Chisel.proxy.getClientPlayer();
                        if (player != null) {
                            player.renderBrokenItemStack(player.getCurrentEquippedItem());
                        }
                    }
                }
            });

            return null;
        }
    }
}
