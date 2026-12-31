package team.chisel.network;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import com.cricketcraft.chisel.api.IChiselItem;

import cpw.mods.fml.common.network.IGuiHandler;
import team.chisel.block.tileentity.TileEntityAutoChisel;
import team.chisel.block.tileentity.TileEntityPresent;
import team.chisel.client.gui.GuiAutoChisel;
import team.chisel.client.gui.GuiChisel;
import team.chisel.client.gui.GuiPresent;
import team.chisel.inventory.ContainerAutoChisel;
import team.chisel.inventory.ContainerChisel;
import team.chisel.inventory.ContainerPresent;
import team.chisel.inventory.InventoryChiselSelection;

public class ChiselGuiHandler implements IGuiHandler {

    /**
     * The chisel gui is only valid while the player actually holds a chisel. The gui id comes from a packet, so a
     * modded or out of sync client can ask for it without holding anything - building a container in that case leaves
     * {@link ContainerChisel#chisel} null and crashes later on the first slot interaction.
     */
    private static ItemStack getHeldChisel(EntityPlayer player) {
        if (player == null) {
            return null;
        }

        ItemStack held = player.getCurrentEquippedItem();
        return held != null && held.getItem() instanceof IChiselItem ? held : null;
    }

    @Override
    public Object getServerGuiElement(int ID, EntityPlayer player, World world, int x, int y, int z) {
        switch (ID) {
            case 0: {
                ItemStack held = getHeldChisel(player);
                return held == null ? null : new ContainerChisel(player.inventory, new InventoryChiselSelection(held));
            }
            case 1: {
                TileEntity tile = world.getTileEntity(x, y, z);
                // Each case has to return or break on its own: falling through used to open the present gui for an
                // auto chisel block, which desyncs the slot layout between client and server
                return tile instanceof TileEntityAutoChisel
                    ? new ContainerAutoChisel(player.inventory, (TileEntityAutoChisel) tile)
                    : null;
            }
            case 2: {
                TileEntity tile = world.getTileEntity(x, y, z);
                return tile instanceof TileEntityPresent
                    ? new ContainerPresent(player.inventory, (TileEntityPresent) tile)
                    : null;
            }
            default:
                return null;
        }
    }

    @Override
    public Object getClientGuiElement(int ID, EntityPlayer player, World world, int x, int y, int z) {
        switch (ID) {
            case 0: {
                ItemStack held = getHeldChisel(player);
                return held == null ? null : new GuiChisel(player.inventory, new InventoryChiselSelection(held));
            }
            case 1: {
                TileEntity tile = world.getTileEntity(x, y, z);
                return tile instanceof TileEntityAutoChisel
                    ? new GuiAutoChisel(player.inventory, (TileEntityAutoChisel) tile)
                    : null;
            }
            case 2: {
                TileEntity tile = world.getTileEntity(x, y, z);
                return tile instanceof TileEntityPresent
                    ? new GuiPresent(player.inventory, (TileEntityPresent) tile)
                    : null;
            }
            default:
                return null;
        }
    }
}
