package team.chisel.network;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import net.minecraft.world.World;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.gameevent.TickEvent.Phase;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import team.chisel.Chisel;
import team.chisel.network.message.MessageAutoChisel;
import team.chisel.network.message.MessageChiselMode;
import team.chisel.network.message.MessageChiselSound;
import team.chisel.network.message.MessagePresentConnect;
import team.chisel.network.message.MessageScrollUpdate;
import team.chisel.network.message.MessageSlotUpdate;

public class PacketHandler {

    public static final SimpleNetworkWrapper INSTANCE = new SimpleNetworkWrapper(Chisel.MOD_ID);

    /** Range in blocks used when a change only matters to players that are close by. */
    public static final double NEARBY_RANGE = 64.0D;

    /**
     * Work handed over by the message handlers. In 1.7.10 {@link SimpleNetworkWrapper} invokes handlers directly on the
     * netty thread, so anything that touches the world, tile entities, inventories or plays sounds has to be moved to
     * the game thread. These queues are drained at the end of every tick.
     */
    private static final Queue<Runnable> serverTasks = new ConcurrentLinkedQueue<Runnable>();
    private static final Queue<Runnable> clientTasks = new ConcurrentLinkedQueue<Runnable>();

    public static void init() {
        int id = 0;

        INSTANCE.registerMessage(MessageChiselSound.Handler.class, MessageChiselSound.class, id++, Side.CLIENT);
        INSTANCE.registerMessage(MessageSlotUpdate.Handler.class, MessageSlotUpdate.class, id++, Side.CLIENT);
        INSTANCE.registerMessage(MessageAutoChisel.Handler.class, MessageAutoChisel.class, id++, Side.CLIENT);
        INSTANCE.registerMessage(MessageChiselMode.Handler.class, MessageChiselMode.class, id++, Side.SERVER);
        INSTANCE.registerMessage(MessagePresentConnect.Handler.class, MessagePresentConnect.class, id++, Side.CLIENT);
        INSTANCE.registerMessage(MessageScrollUpdate.Handler.class, MessageScrollUpdate.class, id++, Side.SERVER);

        FMLCommonHandler.instance()
            .bus()
            .register(new PacketHandler());
    }

    /**
     * Sends a message to every player that is able to see the given position. Sending to the whole dimension (as
     * {@code sendToDimension} does) wakes up every client in it for no reason.
     *
     * @param message The message to send
     * @param world   The world the position is in, must not be a client world
     * @param x       X coordinate
     * @param y       Y coordinate
     * @param z       Z coordinate
     */
    public static void sendToNearby(IMessage message, World world, double x, double y, double z) {
        if (message == null || world == null || world.isRemote) {
            return;
        }

        INSTANCE.sendToAllAround(
            message,
            new NetworkRegistry.TargetPoint(world.provider.dimensionId, x + 0.5, y + 0.5, z + 0.5, NEARBY_RANGE));
    }

    /** Schedules a task to run on the server thread at the end of the current tick. */
    public static void scheduleServerTask(Runnable task) {
        if (task != null) {
            serverTasks.add(task);
        }
    }

    /** Schedules a task to run on the client thread at the end of the current tick. */
    public static void scheduleClientTask(Runnable task) {
        if (task != null) {
            clientTasks.add(task);
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == Phase.END) {
            runTasks(serverTasks);
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == Phase.END) {
            runTasks(clientTasks);
        }
    }

    private static void runTasks(Queue<Runnable> tasks) {
        Runnable task;
        while ((task = tasks.poll()) != null) {
            try {
                task.run();
            } catch (Throwable t) {
                // Never let a malformed packet kill the tick loop
                Chisel.logger.error("Error while handling a Chisel network message", t);
            }
        }
    }
}
