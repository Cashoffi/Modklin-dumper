package dev.modklin.bridge;

import net.minecraft.client.Minecraft;
import net.minecraft.command.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import org.apache.logging.log4j.LogManager;

@Mod(modid = "modklin_bridge", name = "Modklin Bridge", version = "0.1.0",
        acceptedMinecraftVersions = "[1.12.2]", clientSideOnly = true, acceptableRemoteVersions = "*")
public class ModklinBridge {
    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        ClientCommandHandler.instance.registerCommand(new DumpCommand());
    }

    private static class DumpCommand extends CommandBase {
        public String getName() { return "modklin"; }
        public String getUsage(ICommandSender sender) { return "modklin.usage"; }
        public int getRequiredPermissionLevel() { return 0; }

        public void execute(MinecraftServer server, ICommandSender sender, String[] args) {
            if (args.length != 1 || !"dump".equals(args[0])) {
                sender.sendMessage(new TextComponentTranslation(getUsage(sender)));
                return;
            }
            Minecraft mc = Minecraft.getMinecraft();
            sender.sendMessage(new TextComponentTranslation("modklin.start"));
            try {
                Snapshot data = new Snapshot(mc);
                Publisher.publish(mc.gameDir.toPath().resolve(".modklin"), data::write);
                sender.sendMessage(new TextComponentTranslation(data.partial ? "modklin.partial" : "modklin.done",
                        ".modklin/dump/"));
            } catch (Exception | LinkageError failure) {
                LogManager.getLogger("Modklin Bridge").error("Dump failed", failure);
                sender.sendMessage(new TextComponentTranslation("modklin.failed"));
            }
        }
    }
}
