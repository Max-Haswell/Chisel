package team.chisel.item;

import java.util.List;

import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;

import team.chisel.Chisel;
import team.chisel.block.tileentity.TileEntityAutoChisel.Upgrade;

public class ItemUpgrade extends BaseItem {

    // Sized from the enum instead of a magic number, so adding an upgrade cannot overflow this array at load time
    public IIcon[] icons = new IIcon[Upgrade.VALUES.length];

    /**
     * Item damage arrives from NBT and is not guaranteed to be inside the enum range (negative values are legal in
     * NBT), so it always has to be mapped into {@code [0, length)} before it is used as an array index.
     */
    private static int clampDamage(int damage) {
        int length = Upgrade.VALUES.length;
        if (length <= 0) {
            return 0;
        }
        int index = damage % length;
        return index < 0 ? index + length : index;
    }

    public ItemUpgrade(String unlocalizedName) {
        super();
        this.setUnlocalizedName(unlocalizedName);
        this.setCreativeTab(CreativeTabs.tabMaterials);
        setHasSubtypes(true);
        setMaxStackSize(1); // it's easier this way
    }

    @Override
    public IIcon getIconFromDamage(int meta) {
        int index = clampDamage(meta);
        return index < this.icons.length ? this.icons[index] : null;
    }

    @Override
    public void registerIcons(IIconRegister reg) {
        Upgrade[] upgrades = Upgrade.VALUES;
        this.icons = new IIcon[upgrades.length];
        for (int i = 0; i < upgrades.length; i++) {
            this.icons[i] = reg.registerIcon(
                Chisel.MOD_ID + ":upgrade_"
                    + upgrades[i].name()
                        .toLowerCase());
        }
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    @Override
    public void getSubItems(Item item, CreativeTabs tab, List list) {
        for (int i = 0; i < Upgrade.VALUES.length; i++) {
            list.add(new ItemStack(item, 1, i));
        }
    }

    @Override
    public String getUnlocalizedName(ItemStack stack) {
        Upgrade[] upgrades = Upgrade.VALUES;
        return upgrades[clampDamage(stack.getItemDamage())].getUnlocalizedName();
    }
}
