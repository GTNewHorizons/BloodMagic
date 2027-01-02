package WayofTime.alchemicalWizardry.common.commands;

import java.util.List;
import java.util.UUID;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import WayofTime.alchemicalWizardry.api.soulNetwork.SoulNetworkHandler;
import WayofTime.alchemicalWizardry.api.soulNetwork.SoulNetworkIdentity;

public class CommandSN extends CommandBase {

    public CommandSN() {}

    @Override
    public String getCommandName() {
        return "soulnetwork";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    public String getCommandUsage(ICommandSender icommandsender) {
        return "commands.soulnetwork.usage";
    }

    @Override
    public void processCommand(ICommandSender icommandsender, String[] astring) {
        if (astring.length < 2 || astring.length > 3) {
            throw new CommandException("commands.soulnetwork.usage");
        }
        EntityPlayerMP targetPlayer = getPlayer(icommandsender, astring[0]);
        String owner = targetPlayer.getCommandSenderName();
        UUID ownerUuid = SoulNetworkIdentity.getPlayerUuid(targetPlayer);
        if (!SoulNetworkHandler.isNetworkReady(ownerUuid)) {
            throw new CommandException("commands.bmuuid.unresolved");
        }
        boolean needsAmount = "add".equalsIgnoreCase(astring[1]) || "subtract".equalsIgnoreCase(astring[1])
                || "create".equalsIgnoreCase(astring[1]);
        if (needsAmount != (astring.length == 3)) {
            throw new CommandException("commands.soulnetwork.usage");
        }

        if (astring.length >= 2 && astring.length <= 3) {
            if ("add".equalsIgnoreCase(astring[1])) {
                int amount = parseIntBounded(icommandsender, astring[2], 0, Integer.MAX_VALUE);

                SoulNetworkHandler.addCurrentEssenceToMaximum(ownerUuid, amount, Integer.MAX_VALUE);
                func_152373_a(icommandsender, this, "commands.soulnetwork.add.success", amount, owner);
            } else if ("subtract".equalsIgnoreCase(astring[1])) {
                int amount = parseIntBounded(icommandsender, astring[2], 0, Integer.MAX_VALUE);

                if (amount > SoulNetworkHandler.getCurrentEssence(ownerUuid)) {
                    int lp = SoulNetworkHandler.getCurrentEssence(ownerUuid);
                    SoulNetworkHandler.syphonFromNetwork(ownerUuid, lp);
                    func_152373_a(icommandsender, this, "commands.soulnetwork.subtract.success", lp, owner);
                } else {
                    SoulNetworkHandler.syphonFromNetwork(ownerUuid, amount);
                    func_152373_a(icommandsender, this, "commands.soulnetwork.subtract.success", amount, owner);
                }
            } else if ("fill".equalsIgnoreCase(astring[1])) {
                int amount = Integer.MAX_VALUE - SoulNetworkHandler.getCurrentEssence(ownerUuid);
                SoulNetworkHandler.addCurrentEssenceToMaximum(ownerUuid, amount, Integer.MAX_VALUE);
                func_152373_a(icommandsender, this, "commands.soulnetwork.fill.success", owner);
            } else if ("empty".equalsIgnoreCase(astring[1])) {
                SoulNetworkHandler.syphonFromNetwork(ownerUuid, SoulNetworkHandler.getCurrentEssence(ownerUuid));
                func_152373_a(icommandsender, this, "commands.soulnetwork.empty.success", owner);
            } else if ("get".equalsIgnoreCase(astring[1])) {
                int currentEssence = SoulNetworkHandler.getCurrentEssence(ownerUuid);
                func_152373_a(icommandsender, this, "commands.soulnetwork.get.success", currentEssence, owner);
            } else if ("fillMax".equalsIgnoreCase(astring[1])) {
                int currentEssence = SoulNetworkHandler.getCurrentEssence(ownerUuid);
                int maxForUser = SoulNetworkHandler.getMaxEssence(ownerUuid);
                int fillAmount = maxForUser - currentEssence;
                SoulNetworkHandler.addCurrentEssenceToMaximum(ownerUuid, Math.max(0, fillAmount), maxForUser);
                func_152373_a(icommandsender, this, "commands.soulnetwork.fillMax.success", owner);
            } else if ("create".equalsIgnoreCase(astring[1])) {
                int desiredCapacity = parseIntBounded(icommandsender, astring[2], 0, Integer.MAX_VALUE);
                SoulNetworkHandler.setMaxEssenceToMax(ownerUuid, desiredCapacity);
                int actualCapacity = SoulNetworkHandler.getMaxEssence(ownerUuid);
                func_152373_a(icommandsender, this, "commands.soulnetwork.create.success", owner, actualCapacity);
            } else {
                throw new CommandException("commands.soulnetwork.notACommand");
            }
        } else if (astring.length == 1) {
            throw new CommandException("commands.soulnetwork.noCommand");
        }
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender iCommandSender, String[] astring) {
        if (astring.length == 1) {
            return getListOfStringsMatchingLastWord(astring, this.getPlayer());
        } else if (astring.length == 2) {
            return getListOfStringsMatchingLastWord(
                    astring,
                    "add",
                    "subtract",
                    "fill",
                    "empty",
                    "get",
                    "fillMax",
                    "create");
        }

        return null;
    }

    protected String[] getPlayer() {
        return MinecraftServer.getServer().getAllUsernames();
    }

    @Override
    public boolean isUsernameIndex(String[] astring, int par2) {
        return par2 == 0;
    }
}
