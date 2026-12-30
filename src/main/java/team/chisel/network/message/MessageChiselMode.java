package team.chisel.network.message;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

import com.cricketcraft.chisel.api.IAdvancedChisel;
import com.cricketcraft.chisel.api.IChiselItem;
import com.cricketcraft.chisel.api.carving.IChiselMode;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import team.chisel.Chisel;
import team.chisel.item.chisel.ChiselMode;
import team.chisel.network.PacketHandler;
import team.chisel.utils.General;

public class MessageChiselMode implements IMessage {

    public MessageChiselMode() {}

    private String mode;

    public MessageChiselMode(IChiselMode iChiselMode) {
        this.mode = iChiselMode == null ? null : iChiselMode.name();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, mode == null ? "" : mode);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.mode = ByteBufUtils.readUTF8String(buf);
    }

    public static class Handler implements IMessageHandler<MessageChiselMode, IMessage> {

        @Override
        public IMessage onMessage(final MessageChiselMode message, MessageContext ctx) {
            // The mode name comes straight from the client, so it must be treated as untrusted input. Resolve it
            // here, where a bad value is harmless, and only touch the player's inventory on the game thread.
            final String modeName = message.mode;
            if (modeName == null || modeName.isEmpty()) {
                return null;
            }

            final EntityPlayer player = ctx.getServerHandler().playerEntity;
            if (player == null) {
                return null;
            }

            PacketHandler.scheduleServerTask(new Runnable() {

                @Override
                public void run() {
                    ItemStack stack = player.getCurrentEquippedItem();
                    if (stack == null || !(stack.getItem() instanceof IChiselItem)) {
                        return;
                    }

                    IChiselItem chisel = (IChiselItem) stack.getItem();
                    if (!chisel.hasModes(stack)) {
                        // A client must not be able to enable area modes on a chisel that is not supposed to have any
                        return;
                    }

                    IChiselMode mode;
                    if (chisel instanceof IAdvancedChisel) {
                        try {
                            mode = ((IAdvancedChisel) chisel).getMode(stack, modeName);
                        } catch (RuntimeException e) {
                            Chisel.logger.warn("Failed to resolve chisel mode \"{}\" for {}", modeName, chisel);
                            mode = null;
                        }
                    } else {
                        mode = ChiselMode.fromName(modeName);
                    }

                    if (mode != null) {
                        General.setChiselMode(stack, mode);
                    }
                }
            });

            return null;
        }
    }
}
