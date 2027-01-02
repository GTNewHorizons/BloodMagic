package WayofTime.alchemicalWizardry.api.soulNetwork;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;

import cpw.mods.fml.common.FMLCommonHandler;

public final class SoulNetworkIdentity {

    public static final String SHARED_NETWORK_NAME = "Server-wide Soul Network";
    public static final UUID SHARED_NETWORK_UUID = UUID
            .nameUUIDFromBytes("BloodMagic:Server-wide Soul Network".getBytes(StandardCharsets.UTF_8));

    private SoulNetworkIdentity() {}

    static LifeEssenceNetwork migrateVerifiedOwner(World world, UUID uuid, String legacyName) {
        if (world == null || world.isRemote
                || world.provider.dimensionId != 0
                || uuid == null
                || SHARED_NETWORK_UUID.equals(uuid)
                || legacyName == null
                || !legacyName.matches("[A-Za-z0-9_]{1,16}")) {
            throw new IllegalArgumentException("Invalid soul network ownership");
        }

        return SoulNetworkHandler.migrateNetwork(world, uuid, legacyName);
    }

    public static UUID resolveLegacyOwner(String legacyName) {
        if (!SoulNetworkHandler.isServerThread()) {
            return null;
        }

        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();

        if (server == null || server.worldServers == null || server.worldServers.length == 0) {
            return null;
        }

        return SoulNetworkMigration.resolveLegacyOwner(server.worldServers[0], legacyName);
    }

    public static UUID parseNetworkUuid(String key) {
        if (key == null || key.length() != 36) {
            return null;
        }
        try {
            UUID uuid = UUID.fromString(key);
            return uuid.toString().equalsIgnoreCase(key) ? uuid : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static UUID resolveNetworkKey(String key) {
        UUID uuid = parseNetworkUuid(key);
        return uuid == null ? resolveLegacyOwner(key) : uuid;
    }

    public static UUID resolveEventOwner(UUID original, UUID selected, String key) {
        if (original == null || selected == null) {
            return null;
        }
        if (original.toString().equals(key)) {
            return selected;
        }
        UUID legacySelection = parseNetworkUuid(key);
        if (legacySelection == null || (!original.equals(selected) && !selected.equals(legacySelection))) {
            return null;
        }
        return legacySelection;
    }

    public static java.util.List<String> getRegistrationDetails(UUID uuid) {
        SoulNetworkHandler.requireServerThread();
        return SoulNetworkMigration.getRegistrationDetails(getOverworld(), uuid);
    }

    public static void registerVerifiedLegacyOwner(UUID uuid, String legacyName) {
        SoulNetworkHandler.requireServerThread();
        migrateVerifiedOwner(getOverworld(), uuid, legacyName);
    }

    public static void registerNewOwner(UUID uuid) {
        SoulNetworkHandler.requireServerThread();

        if (uuid == null || SHARED_NETWORK_UUID.equals(uuid)) {
            throw new IllegalArgumentException("Invalid soul network UUID");
        }

        SoulNetworkMigration.createNativeNetwork(getOverworld(), uuid);
    }

    public static void registerVerifiedEmptyLegacyOwner(UUID uuid, String legacyName) {
        SoulNetworkHandler.requireServerThread();
        if (uuid == null || SHARED_NETWORK_UUID.equals(uuid)
                || legacyName == null
                || !legacyName.matches("[A-Za-z0-9_]{1,16}")) {
            throw new IllegalArgumentException("Invalid soul network ownership");
        }
        SoulNetworkMigration.migrateEmpty(getOverworld(), uuid, legacyName);
    }

    public static void registerVerifiedCaseAlias(UUID uuid, String legacyName) {
        SoulNetworkMigration.claimCaseAlias(getOverworld(), uuid, legacyName);
    }

    public static void reconcileVerifiedLegacyOwner(UUID uuid, String legacyName, int credit) {
        SoulNetworkMigration.reconcile(getOverworld(), uuid, legacyName, credit);
    }

    public static void registerSharedNetwork() {
        SoulNetworkHandler.requireServerThread();
        SoulNetworkMigration.ensureSharedNetwork(getOverworld());
    }

    private static World getOverworld() {
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();

        if (server == null || server.worldServers == null
                || server.worldServers.length == 0
                || server.worldServers[0] == null) {
            throw new IllegalStateException("Soul network world unavailable");
        }

        return server.worldServers[0];
    }

    public static UUID getPlayerUuid(EntityPlayer player) {
        return player.getGameProfile().getId();
    }

    public static UUID resolveOnlinePlayer(String ownerName) {
        if (ownerName == null || ownerName.isEmpty()) {
            return null;
        }

        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();

        if (server == null || server.getConfigurationManager() == null) {
            return null;
        }

        EntityPlayerMP player = server.getConfigurationManager().func_152612_a(ownerName);

        if (player == null) {
            return null;
        }

        return getPlayerUuid(player);
    }
}
