package team.chisel.item.chisel;

import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.oredict.OreDictionary;

import com.cricketcraft.chisel.api.IChiselItem;
import com.cricketcraft.chisel.api.carving.ICarvingGroup;
import com.cricketcraft.chisel.api.carving.ICarvingVariation;
import com.cricketcraft.chisel.api.carving.IChiselMode;
import com.google.common.collect.Queues;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent.Phase;
import cpw.mods.fml.common.gameevent.TickEvent.ServerTickEvent;
import team.chisel.Chisel;
import team.chisel.carving.Carving;
import team.chisel.utils.General;

public final class ChiselController {

    protected static class GuiOpen implements Runnable {

        private final EntityPlayer player;
        private final ItemStack stack;

        public GuiOpen(EntityPlayer player, ItemStack stack) {
            this.player = player;
            this.stack = stack;
        }

        @Override
        public void run() {
            ItemStack current = player.getCurrentEquippedItem();
            if (current != null) {
                if (ItemStack.areItemStacksEqual(stack, current) && ItemStack.areItemStackTagsEqual(stack, current)) {
                    player.openGui(Chisel.instance, 0, player.worldObj, 0, 0, 0);
                }
            }
        }
    }

    public static final ChiselController INSTANCE = new ChiselController();

    final Queue<GuiOpen> openQueue = Queues.newArrayDeque();

    private ChiselController() {}

    public void preInit() {
        MinecraftForge.EVENT_BUS.register(this);
        FMLCommonHandler.instance()
            .bus()
            .register(this);
    }

    private static long variationKey(Block block, int metadata) {
        return ((long) Block.getIdFromBlock(block) << 32) | (metadata & 0xFFFFFFFFL);
    }

    @SubscribeEvent
    public void onInteract(PlayerInteractEvent event) {
        ItemStack held = event.entityPlayer.getCurrentEquippedItem();
        int slot = event.entityPlayer.inventory.currentItem;

        // Prevents a crash when activated from a Battlegear slot.
        if (slot > 8 || slot < 0) {
            return;
        }

        if (held == null || !(held.getItem() instanceof IChiselItem)) {
            return;
        }

        IChiselItem chisel = (IChiselItem) held.getItem();

        if (event.action == PlayerInteractEvent.Action.LEFT_CLICK_BLOCK) {
            // The face of an interact event is only a valid side for block actions; other mods fire this event with
            // -1, which used to index (and crash on) ForgeDirection.VALID_DIRECTIONS
            if (event.face < 0 || event.face >= ForgeDirection.VALID_DIRECTIONS.length) {
                return;
            }

            boolean shifting = event.entityPlayer.isSneaking();
            int x = event.x, y = event.y, z = event.z;
            Block block = event.world.getBlock(x, y, z);
            int metadata = event.world.getBlockMetadata(x, y, z);
            ICarvingGroup group = Carving.chisel.getGroup(block, metadata);

            if (group == null) {
                return;
            }

            TileEntity te = event.world.getTileEntity(x, y, z);
            if (te != null) {
                // Don't support chiseling tile entities
                return;
            }

            List<ICarvingVariation> list = group.getVariations();

            // Add everything the ore dictionary knows about that the group does not list yet. A set keeps this from
            // being a quadratic scan (groups can hold dozens of variations) on every single click.
            String oreName = group.getOreName();
            if (oreName != null) {
                Set<Long> known = new HashSet<Long>();
                for (ICarvingVariation knownVariation : list) {
                    known.add(variationKey(knownVariation.getBlock(), knownVariation.getBlockMeta()));
                }

                for (ItemStack stack : OreDictionary.getOres(oreName)) {
                    if (stack == null || stack.getItem() == null) {
                        continue;
                    }

                    Block oreBlock = Block.getBlockFromItem(stack.getItem());
                    if (oreBlock == null) {
                        continue;
                    }

                    ICarvingVariation v = General.getVariation(stack);
                    if (v != null && known.add(variationKey(oreBlock, stack.getItemDamage()))) {
                        list.add(v);
                    }
                }
            }

            ICarvingVariation[] variations = list.toArray(new ICarvingVariation[] {});
            if (variations.length == 0) {
                return;
            }

            if (chisel.canChiselBlock(event.world, event.entityPlayer, x, y, z, block, metadata)) {
                ItemStack target = General.getChiselTarget(held);
                // Defense in depth: a chisel that is not supposed to have modes must never apply an area mode,
                // whatever ends up in its NBT
                IChiselMode mode = chisel.hasModes(held) ? General.getChiselMode(held) : ChiselMode.SINGLE;
                ForgeDirection sideHit = ForgeDirection.VALID_DIRECTIONS[event.face];

                if (target != null) {
                    for (ICarvingVariation v : variations) {
                        if (v.getBlock() == Block.getBlockFromItem(target.getItem())
                            && v.getBlockMeta() == target.getItemDamage()) {
                            mode.chiselAll(event.entityPlayer, event.world, x, y, z, sideHit, v);
                        }
                    }
                } else {
                    int idx = 0;
                    for (int i = 0; i < variations.length; i++) {
                        ICarvingVariation v = variations[i];
                        if (v.getBlock() == block && v.getBlockMeta() == metadata) {
                            idx = i + variations.length + (shifting ? -1 : 1);
                            idx %= variations.length;
                        }
                    }

                    ICarvingVariation newVar = variations[idx];
                    mode.chiselAll(event.entityPlayer, event.world, x, y, z, sideHit, newVar);
                    event.entityPlayer.inventory.currentItem = slot;
                }
            }
        }
    }

    // This still shows the block being broken, but it's better than nothing
    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        ItemStack stack = event.getPlayer()
            .getCurrentEquippedItem();
        if (event.getPlayer().capabilities.isCreativeMode && stack != null && stack.getItem() instanceof IChiselItem) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void openQueuedGui(ServerTickEvent event) {
        if (event.phase == Phase.END) {
            GuiOpen open = openQueue.poll();
            if (open != null) {
                open.run();
            }
        }
    }

    public void queueOpenGui(EntityPlayer player, ItemStack stack) {
        openQueue.add(new GuiOpen(player, stack));
    }

}
