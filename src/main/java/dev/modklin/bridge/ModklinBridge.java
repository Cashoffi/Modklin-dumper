package dev.modklin.bridge;

import net.minecraft.client.Minecraft;
import net.minecraft.command.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

@Mod(modid = "modklin_bridge", name = "Modklin Bridge", version = "0.1.0",
        acceptedMinecraftVersions = "[1.12.2]", clientSideOnly = true, acceptableRemoteVersions = "*")
public class ModklinBridge {
    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        DumpCommand command = new DumpCommand();
        ClientCommandHandler.instance.registerCommand(command);
        MinecraftForge.EVENT_BUS.register(command);
    }

    public static class DumpCommand extends CommandBase {
        private RenderJob job;

        @SubscribeEvent
        public void render(TickEvent.RenderTickEvent event) {
            if (event.phase == TickEvent.Phase.END && job != null && job.frame()) job = null;
        }

        public String getName() { return "modklin"; }
        public String getUsage(ICommandSender sender) { return "modklin.usage"; }
        public int getRequiredPermissionLevel() { return 0; }

        public void execute(MinecraftServer server, ICommandSender sender, String[] args) {
            boolean icons = args.length == 2 && "icons".equals(args[1]);
            if ((args.length != 1 && !icons) || !"dump".equals(args[0])) {
                sender.sendMessage(new TextComponentTranslation(getUsage(sender)));
            } else if (job != null) {
                sender.sendMessage(new TextComponentTranslation("modklin.busy"));
            } else {
                job = new RenderJob(Minecraft.getMinecraft(), sender, icons);
            }
        }
    }
}
