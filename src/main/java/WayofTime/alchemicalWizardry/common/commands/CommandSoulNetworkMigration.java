package WayofTime.alchemicalWizardry.common.commands;

import java.util.UUID;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.util.ChatComponentTranslation;

import WayofTime.alchemicalWizardry.api.soulNetwork.SoulNetworkHandler;
import WayofTime.alchemicalWizardry.api.soulNetwork.SoulNetworkIdentity;

public class CommandSoulNetworkMigration extends CommandBase {

    @Override
    public String getCommandName() {
        return "bmuuid";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 4;
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "commands.bmuuid.usage";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length == 0) {
            throw new WrongUsageException(getCommandUsage(sender));
        }

        try {
            UUID uuid;
            switch (args[0]) {
                case "shared":
                    if (args.length != 1) throw new WrongUsageException(getCommandUsage(sender));
                    SoulNetworkIdentity.registerSharedNetwork();
                    uuid = SoulNetworkIdentity.SHARED_NETWORK_UUID;
                    break;
                case "status":
                    if (args.length != 2) throw new WrongUsageException(getCommandUsage(sender));
                    uuid = parseUuid(args[1]);
                    break;
                case "balance":
                    if (args.length != 2) throw new WrongUsageException(getCommandUsage(sender));
                    uuid = parseUuid(args[1]);
                    break;
                case "set-lp":
                    if (args.length != 3) throw new WrongUsageException(getCommandUsage(sender));
                    uuid = parseUuid(args[1]);
                    int amount = Integer.parseInt(args[2]);
                    if (amount < 0) throw new WrongUsageException(getCommandUsage(sender));
                    if (!SoulNetworkHandler.isNetworkReady(uuid))
                        throw new CommandException("commands.bmuuid.unresolved");
                    SoulNetworkHandler.setCurrentEssence(uuid, amount);
                    break;
                case "new":
                    if (args.length != 2) throw new WrongUsageException(getCommandUsage(sender));
                    uuid = parseUuid(args[1]);
                    SoulNetworkIdentity.registerNewOwner(uuid);
                    break;
                case "migrate":
                    if (args.length != 3) throw new WrongUsageException(getCommandUsage(sender));
                    uuid = parseUuid(args[2]);
                    SoulNetworkIdentity.registerVerifiedLegacyOwner(uuid, args[1]);
                    break;
                case "claim-empty":
                    if (args.length != 3) throw new WrongUsageException(getCommandUsage(sender));
                    uuid = parseUuid(args[2]);
                    SoulNetworkIdentity.registerVerifiedEmptyLegacyOwner(uuid, args[1]);
                    break;
                case "claim-case":
                    if (args.length != 3) throw new WrongUsageException(getCommandUsage(sender));
                    uuid = parseUuid(args[2]);
                    SoulNetworkIdentity.registerVerifiedCaseAlias(uuid, args[1]);
                    break;
                case "reconcile":
                    if (args.length != 4) throw new WrongUsageException(getCommandUsage(sender));
                    uuid = parseUuid(args[2]);
                    SoulNetworkIdentity.reconcileVerifiedLegacyOwner(uuid, args[1], Integer.parseInt(args[3]));
                    break;
                default:
                    throw new WrongUsageException(getCommandUsage(sender));
            }

            String status = SoulNetworkHandler.isNetworkReady(uuid) ? "commands.bmuuid.ready"
                    : SoulNetworkHandler.isNetworkRegistered(uuid) ? "commands.bmuuid.blocked"
                            : "commands.bmuuid.unregistered";
            sender.addChatMessage(new ChatComponentTranslation(status, uuid.toString()));
            if ("status".equals(args[0])) {
                for (String claim : SoulNetworkIdentity.getRegistrationDetails(uuid)) {
                    sender.addChatMessage(new ChatComponentTranslation("commands.bmuuid.claim", claim));
                }
            }
            if (SoulNetworkHandler.isNetworkReady(uuid)) {
                sender.addChatMessage(
                        new ChatComponentTranslation(
                                "commands.bmuuid.balance",
                                SoulNetworkHandler.getCurrentEssence(uuid),
                                SoulNetworkHandler.getMaxEssence(uuid),
                                SoulNetworkHandler.getCurrentMaxOrb(uuid)));
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new CommandException("commands.bmuuid.failed", e.getMessage());
        }
    }

    private static UUID parseUuid(String value) {
        UUID uuid = UUID.fromString(value);
        if (!uuid.toString().equalsIgnoreCase(value)) {
            throw new IllegalArgumentException("Invalid UUID");
        }
        return uuid;
    }
}
