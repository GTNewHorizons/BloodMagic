package WayofTime.alchemicalWizardry.api.soulNetwork;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

final class SoulNetworkMigration {

    private static final String REGISTRY_NAME = "BloodMagic_UUID_Migrations";
    private static final String VERSION = "version";
    private static final String ONBOARDING = "onboarding";
    private static final String AUTOMATIC = "automatic";
    private static final String VERIFIED = "verified";
    private static final String ALIAS_PREFIX = "alias.";
    private static final String PROVENANCE_PREFIX = "provenance.";
    private static final String CASE_PREFIX = "case.";
    private static final String MERGE_PREFIX = "merge.";
    private static final String CASE_MERGE_PREFIX = "merge-case.";
    private static final String VERIFIED_OWNERS_NAME = "BloodMagic_VerifiedOwners";
    private static final Map<World, Map<UUID, Map<String, String>>> MERGE_INDEX = new WeakHashMap<>();
    private static final Map<World, Properties> REGISTRY_CACHE = new WeakHashMap<>();
    private static final Map<World, Map<UUID, String>> UUID_INDEX = new WeakHashMap<>();
    private static final Map<World, Set<UUID>> VALIDATED_NETWORKS = new WeakHashMap<>();
    private static final Map<World, Set<UUID>> REPORTED_FAILURES = new WeakHashMap<>();
    private static final Set<World> REPORTED_REGISTRY_FAILURES = java.util.Collections
            .newSetFromMap(new WeakHashMap<>());

    private SoulNetworkMigration() {}

    static synchronized LifeEssenceNetwork migrate(World world, UUID uuid, String legacyName, String saveName) {
        SoulNetworkHandler.requireServerThread();
        if (world != null && !world.isRemote
                && world.provider.dimensionId == 0
                && uuid != null
                && validName(legacyName)
                && validReservedOwner(uuid, legacyName)
                && !SoulNetworkIdentity.SHARED_NETWORK_UUID.equals(uuid)
                && isRegistered(world, uuid)
                && "".equals(UUID_INDEX.get(world).get(uuid))) {
            LifeEssenceNetwork target = getVerifiedNetwork(world, uuid);
            if (uuid.equals(resolveLegacyOwner(world, legacyName))) {
                return target;
            }
            if (target.getCurrentEssence() == 0 && target.getMaxEssence() == 1
                    && target.getMaxOrb() == 0
                    && target.getReconciliationKeys().isEmpty()) {
                Path source = world.getSaveHandler().getMapFileFromName(legacyName).toPath();
                try {
                    requireExactFileName(source);
                    return reconcile(world, uuid, legacyName, readNetwork(source).getInteger("currentEssence"));
                } catch (IOException e) {
                    throw new IllegalStateException("Unable to migrate soul network: " + legacyName, e);
                }
            }
        }
        return migrate(world, uuid, legacyName, saveName, false);
    }

    static synchronized LifeEssenceNetwork migrateEmpty(World world, UUID uuid, String legacyName) {
        SoulNetworkHandler.requireServerThread();
        if (world == null || world.isRemote
                || world.provider.dimensionId != 0
                || uuid == null
                || !validName(legacyName)
                || !validReservedOwner(uuid, legacyName)) {
            throw new IllegalArgumentException("Invalid soul network ownership");
        }

        if (isRegistered(world, uuid) && !legacyName.equals(UUID_INDEX.get(world).get(uuid))) {
            return claimEmptyAlias(world, uuid, legacyName);
        }

        return migrate(world, uuid, legacyName, SoulNetworkHandler.getNetworkSaveName(uuid), true);
    }

    private static LifeEssenceNetwork claimEmptyAlias(World world, UUID uuid, String legacyName) {
        try {
            Path registry = world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath();
            Properties claims = new Properties();
            claims.putAll(getRegistry(world, registry));

            String suffix = legacyName.toLowerCase(Locale.ROOT);
            String key = ALIAS_PREFIX + suffix;
            String expected = uuid + "|" + legacyName + "|committed";

            if (claims.containsKey("owner." + suffix) || claims.containsKey(MERGE_PREFIX + suffix)
                    || (claims.containsKey(key) && !expected.equals(claims.getProperty(key)))) {
                throw new IllegalStateException("Conflicting legacy owner: " + legacyName);
            }

            requireAbsentLegacyNetwork(world, legacyName);

            if (!isReady(world, uuid)) {
                throw new IllegalStateException("UUID network must be ready before claiming an alias: " + uuid);
            }

            LifeEssenceNetwork network = getVerifiedNetwork(world, uuid);
            if (!expected.equals(claims.getProperty(key))) {
                requireUnclaimedSource(world, legacyName);
                claims.putAll(getRegistry(world, registry));
                claims.setProperty(key, expected);
                saveRegistry(world, registry, claims);
            }
            return network;
        } catch (IOException e) {
            throw new IllegalStateException("Unable to verify legacy alias: " + legacyName, e);
        }
    }

    private static void requireAbsentLegacyNetwork(World world, String legacyName) throws IOException {
        Path source = world.getSaveHandler().getMapFileFromName(legacyName).toPath();
        requireExactFileName(source);
        if (!Files.notExists(source) || SoulNetworkHandler.loadNetwork(world, legacyName) != null) {
            throw new IllegalStateException(
                    "Separate legacy network exists; automatic merging is prohibited: " + legacyName);
        }
    }

    static synchronized void initializeOnboarding(World world) {
        SoulNetworkHandler.requireServerThread();
        if (world == null || world.isRemote || world.provider.dimensionId != 0) {
            return;
        }

        try {
            Path registry = world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath();
            Properties claims = new Properties();
            claims.putAll(getRegistry(world, registry));

            if (!claims.containsKey(ONBOARDING)) {
                claims.setProperty(ONBOARDING, VERIFIED);
                saveRegistry(world, registry, claims);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Unable to initialize soul network onboarding", e);
        }
    }

    static synchronized void importVerifiedOwners(World world) {
        SoulNetworkHandler.requireServerThread();
        Path file = world.getSaveHandler().getMapFileFromName(VERIFIED_OWNERS_NAME).toPath();
        if (Files.notExists(file)) {
            return;
        }

        try {
            requireExactFileName(file);
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Invalid verified ownership file");
            }
            Properties verified = uniqueProperties();
            try (InputStream input = Files.newInputStream(file)) {
                verified.load(input);
            }

            Set<UUID> uuids = new HashSet<>();
            Set<String> names = new HashSet<>();
            for (String name : verified.stringPropertyNames()) {
                UUID uuid = UUID.fromString(verified.getProperty(name));
                if (!validName(name) || SoulNetworkIdentity.SHARED_NETWORK_NAME.equals(name)
                        || !uuid.toString().equals(verified.getProperty(name))
                        || !validReservedOwner(uuid, name)
                        || !uuids.add(uuid)
                        || !names.add(name.toLowerCase(Locale.ROOT))) {
                    throw new IOException("Conflicting verified ownership file");
                }
            }

            for (String name : verified.stringPropertyNames()) {
                UUID uuid = UUID.fromString(verified.getProperty(name));
                if (uuid.equals(resolveLegacyOwner(world, name))) {
                    continue;
                }
                try {
                    migrate(world, uuid, name, SoulNetworkHandler.getNetworkSaveName(uuid));
                } catch (RuntimeException e) {
                    cpw.mods.fml.common.FMLLog
                            .severe("Unable to import Blood Magic owner %s: %s", name, e.getMessage());
                }
            }
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Unable to import verified soul network owners", e);
        }
    }

    static synchronized void onboardPlayer(World world, UUID uuid) {
        SoulNetworkHandler.requireServerThread();
        if (world == null || world.isRemote
                || world.provider.dimensionId != 0
                || uuid == null
                || SoulNetworkIdentity.SHARED_NETWORK_UUID.equals(uuid)) {
            return;
        }

        try {
            Path registry = world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath();
            Properties claims = getRegistry(world, registry);

            String claim = claims.getProperty("native." + uuid);
            if (!UUID_INDEX.get(world).containsKey(uuid) || (uuid + "||pending").equals(claim)) {
                createNativeNetwork(world, uuid);
            }
        } catch (IOException | RuntimeException e) {
            if (REPORTED_FAILURES.computeIfAbsent(world, ignored -> new HashSet<>()).add(uuid)) {
                cpw.mods.fml.common.FMLLog.severe("Unable to onboard Blood Magic player %s: %s", uuid, e.getMessage());
            }
        }
    }

    private static LifeEssenceNetwork migrate(World world, UUID uuid, String legacyName, String saveName,
            boolean emptyAllowed) {
        SoulNetworkHandler.requireServerThread();
        if (world == null || world.isRemote
                || world.provider.dimensionId != 0
                || uuid == null
                || !validName(legacyName)
                || !validReservedOwner(uuid, legacyName)) {
            throw new IllegalArgumentException("Invalid soul network migration");
        }

        try {
            Path registry = world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath();
            Path destination = world.getSaveHandler().getMapFileFromName(saveName).toPath();
            Path source = world.getSaveHandler().getMapFileFromName(legacyName).toPath();
            requireExactFileName(source);
            requireExactFileName(destination);
            String key = "owner." + legacyName.toLowerCase(Locale.ROOT);
            String pending = uuid + "|" + legacyName + (emptyAllowed ? "|pending-empty" : "|pending");
            String committed = uuid + "|" + legacyName + "|committed";

            Properties claims = new Properties();
            claims.putAll(getRegistry(world, registry));
            String claim = claims.getProperty(key);

            if (claim == null) {
                requireUnclaimedSource(world, legacyName);
            }
            if (claims.containsKey(ALIAS_PREFIX + legacyName.toLowerCase(Locale.ROOT))
                    || claims.containsKey(MERGE_PREFIX + legacyName.toLowerCase(Locale.ROOT))
                    || (claim != null && !claim.equals(pending) && !claim.equals(committed))) {
                throw new IllegalStateException("Conflicting legacy owner: " + legacyName);
            }

            for (String otherKey : claims.stringPropertyNames()) {
                if (!isMetadata(otherKey) && !isSecondary(otherKey)
                        && !otherKey.equals(key)
                        && claims.getProperty(otherKey).startsWith(uuid + "|")) {
                    throw new IllegalStateException("Conflicting UUID owner: " + uuid);
                }
            }

            if (!Files.notExists(destination)) {
                NBTTagCompound saved = readNetwork(destination);
                verifyProvenance(claims, uuid, saved);

                if (claim == null || !legacyName.equals(saved.getString("migratedFrom"))) {
                    throw new IllegalStateException("Unverified UUID network: " + uuid);
                }

                LifeEssenceNetwork existing = SoulNetworkHandler.loadNetwork(world, saveName);

                if (existing == null || !legacyName.equals(existing.getMigratedFrom())
                        || !validProvenance(claims, uuid, existing.getNetworkOwnerUuid())) {
                    throw new IllegalStateException("Unable to load UUID network: " + uuid);
                }

                if (pending.equals(claim)) {
                    verifyPendingSource(world, source, legacyName, saved, emptyAllowed);
                    claims.setProperty(key, committed);
                    saveRegistry(world, registry, claims);
                }

                LifeEssenceNetwork legacy = SoulNetworkHandler.loadNetwork(world, legacyName);

                if (legacy != null) {
                    legacy.retireTo(existing);
                }

                return existing;
            }

            if (committed.equals(claim) || SoulNetworkHandler.loadNetwork(world, saveName) != null) {
                throw new IllegalStateException("Missing UUID network: " + uuid);
            }

            LifeEssenceNetwork legacy = SoulNetworkHandler.loadNetwork(world, legacyName);
            LifeEssenceNetwork migrated;

            if (Files.notExists(source)) {
                if (!emptyAllowed || legacy != null) {
                    throw new IllegalStateException("Missing legacy soul network: " + legacyName);
                }
                migrated = new LifeEssenceNetwork(saveName);
            } else {
                if (emptyAllowed) {
                    throw new IllegalStateException("Legacy network exists; use migration instead: " + legacyName);
                }
                NBTTagCompound saved = readNetwork(source);
                if (legacy == null || !legacy.getMigratedFrom().isEmpty()
                        || !legacy.getNetworkOwnerUuid().isEmpty()
                        || !saved.getString("migratedFrom").isEmpty()
                        || saved.hasKey("networkOwnerUuid")
                        || !matches(legacy, saved)) {
                    throw new IllegalStateException("Legacy network must be saved before migration: " + legacyName);
                }
                migrated = legacy.copyTo(saveName);
            }

            migrated.setMigratedFrom(legacyName);
            migrated.setNetworkOwnerUuid(uuid);

            if (claim == null) {
                claims.setProperty(key, pending);
                saveRegistry(world, registry, claims);
            }

            NBTTagCompound data = new NBTTagCompound();
            migrated.writeToNBT(data);
            NBTTagCompound root = new NBTTagCompound();
            root.setTag("data", data);

            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            CompressedStreamTools.writeCompressed(root, bytes);

            if (!Files.notExists(destination)) {
                throw new IllegalStateException("UUID network already exists: " + uuid);
            }

            writeAtomically(destination, bytes.toByteArray());
            claims.setProperty(key, committed);
            claims.setProperty(PROVENANCE_PREFIX + uuid, uuid.toString());
            saveRegistry(world, registry, claims);
            migrated.setDirty(false);
            world.setItemData(saveName, migrated);
            if (legacy != null) {
                legacy.retireTo(migrated);
            }

            return migrated;
        } catch (IOException e) {
            throw new IllegalStateException("Unable to migrate soul network: " + legacyName, e);
        }
    }

    static synchronized LifeEssenceNetwork getClaimedNetwork(World world, String legacyName) {
        if (!validName(legacyName)) {
            return null;
        }

        if (world == null || world.isRemote || world.provider.dimensionId != 0) {
            throw new IllegalArgumentException("Invalid soul network world");
        }

        try {
            Path registry = world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath();
            Properties claims = getRegistry(world, registry);
            String claim = claims.getProperty("owner." + legacyName.toLowerCase(Locale.ROOT));

            if (claim == null) {
                return null;
            }

            String[] parts = claim.split("\\|", -1);

            if (!legacyName.equals(parts[1])) {
                throw new IllegalStateException("Conflicting legacy owner: " + legacyName);
            }

            if (!"committed".equals(parts[2])) {
                throw new IllegalStateException("Pending soul network migration: " + legacyName);
            }

            UUID uuid = UUID.fromString(parts[0]);
            String saveName = SoulNetworkHandler.getNetworkSaveName(uuid);
            Set<UUID> validated = VALIDATED_NETWORKS.computeIfAbsent(world, key -> new HashSet<>());

            if (!validated.contains(uuid)) {
                Path destination = world.getSaveHandler().getMapFileFromName(saveName).toPath();
                NBTTagCompound saved = readNetwork(destination);
                verifyProvenance(claims, uuid, saved);

                if (!legacyName.equals(saved.getString("migratedFrom"))) {
                    throw new IllegalStateException("Conflicting UUID network: " + uuid);
                }
            }

            LifeEssenceNetwork network = SoulNetworkHandler.loadNetwork(world, saveName);

            if (network == null || !legacyName.equals(network.getMigratedFrom())
                    || !validProvenance(claims, uuid, network.getNetworkOwnerUuid())) {
                validated.remove(uuid);
                throw new IllegalStateException("Unable to load UUID network: " + uuid);
            }

            validated.add(uuid);
            return network;
        } catch (IOException e) {
            throw new IllegalStateException("Unable to resolve soul network: " + legacyName, e);
        }
    }

    static synchronized LifeEssenceNetwork createNativeNetwork(World world, UUID uuid) {
        SoulNetworkHandler.requireServerThread();

        if (world == null || world.isRemote
                || world.provider.dimensionId != 0
                || uuid == null
                || SoulNetworkIdentity.SHARED_NETWORK_UUID.equals(uuid)) {
            throw new IllegalArgumentException("Invalid soul network identity");
        }

        try {
            Path registry = world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath();
            String saveName = SoulNetworkHandler.getNetworkSaveName(uuid);
            Path destination = world.getSaveHandler().getMapFileFromName(saveName).toPath();

            requireExactFileName(destination);
            Properties claims = new Properties();
            claims.putAll(getRegistry(world, registry));

            String key = "native." + uuid;
            String pending = uuid + "||pending";
            String committed = uuid + "||committed";
            String claim = claims.getProperty(key);

            if (UUID_INDEX.get(world).containsKey(uuid) && claim == null) {
                throw new IllegalStateException("UUID already has a migrated network: " + uuid);
            }

            if (!Files.notExists(destination)) {
                if (claim == null) {
                    throw new IllegalStateException("Unverified UUID network: " + uuid);
                }

                NBTTagCompound saved = readNetwork(destination);
                verifyProvenance(claims, uuid, saved);

                if (!saved.getString("migratedFrom").isEmpty()) {
                    throw new IllegalStateException("Conflicting native network: " + uuid);
                }

                LifeEssenceNetwork existing = SoulNetworkHandler.loadNetwork(world, saveName);

                if (existing == null || !existing.getMigratedFrom().isEmpty()
                        || !validProvenance(claims, uuid, existing.getNetworkOwnerUuid())) {
                    throw new IllegalStateException("Unable to load native network: " + uuid);
                }

                if (pending.equals(claim)) {
                    if (!matches(new LifeEssenceNetwork(saveName), saved)) {
                        throw new IllegalStateException("Conflicting pending native network: " + uuid);
                    }
                    claims.setProperty(key, committed);
                    saveRegistry(world, registry, claims);
                }

                return existing;
            }

            if (committed.equals(claim) || SoulNetworkHandler.loadNetwork(world, saveName) != null) {
                throw new IllegalStateException("Missing native network: " + uuid);
            }

            LifeEssenceNetwork network = new LifeEssenceNetwork(saveName);
            network.setNetworkOwnerUuid(uuid);

            if (claim == null) {
                claims.setProperty(key, pending);
                saveRegistry(world, registry, claims);
            }

            NBTTagCompound data = new NBTTagCompound();
            network.writeToNBT(data);

            NBTTagCompound root = new NBTTagCompound();
            root.setTag("data", data);

            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            CompressedStreamTools.writeCompressed(root, bytes);

            if (!Files.notExists(destination)) {
                throw new IllegalStateException("UUID network already exists: " + uuid);
            }

            writeAtomically(destination, bytes.toByteArray());

            claims.setProperty(key, committed);
            claims.setProperty(PROVENANCE_PREFIX + uuid, uuid.toString());
            saveRegistry(world, registry, claims);
            world.setItemData(saveName, network);

            return network;
        } catch (IOException e) {
            throw new IllegalStateException("Unable to create native soul network: " + uuid, e);
        }
    }

    private static LifeEssenceNetwork getNativeNetwork(World world, UUID uuid) throws IOException {
        Path registry = world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath();
        Properties claims = getRegistry(world, registry);

        if (!(uuid + "||committed").equals(claims.getProperty("native." + uuid))) {
            throw new IllegalStateException("Uncommitted native network: " + uuid);
        }

        String saveName = SoulNetworkHandler.getNetworkSaveName(uuid);
        Set<UUID> validated = VALIDATED_NETWORKS.computeIfAbsent(world, key -> new HashSet<>());

        if (!validated.contains(uuid)) {
            Path destination = world.getSaveHandler().getMapFileFromName(saveName).toPath();

            NBTTagCompound saved = readNetwork(destination);
            verifyProvenance(claims, uuid, saved);
            if (!saved.getString("migratedFrom").isEmpty()) {
                throw new IllegalStateException("Conflicting native network: " + uuid);
            }
        }

        LifeEssenceNetwork network = SoulNetworkHandler.loadNetwork(world, saveName);

        if (network == null || !network.getMigratedFrom().isEmpty()
                || !validProvenance(claims, uuid, network.getNetworkOwnerUuid())) {
            validated.remove(uuid);
            throw new IllegalStateException("Unable to load native network: " + uuid);
        }

        validated.add(uuid);
        return network;
    }

    static synchronized UUID resolveLegacyOwner(World world, String legacyName) {
        if (world == null || world.isRemote || world.provider.dimensionId != 0 || !validName(legacyName)) {
            return null;
        }

        try {
            Path registry = world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath();
            Properties claims = getRegistry(world, registry);
            String suffix = legacyName.toLowerCase(Locale.ROOT);
            String claim = claims.getProperty(CASE_MERGE_PREFIX + legacyName);
            if (claim == null) {
                claim = historicalClaim(claims, suffix);
            }
            if (claim == null) {
                return null;
            }

            String[] parts = claim.split("\\|", -1);
            UUID uuid = UUID.fromString(parts[0]);
            if (!legacyName.equals(parts[1])) {
                if (!(uuid + "|" + legacyName + "|committed").equals(claims.getProperty(CASE_PREFIX + legacyName))) {
                    return null;
                }
                requireExactFileName(world.getSaveHandler().getMapFileFromName(parts[1]).toPath());
            }

            if (!isCommitted(parts[2])) {
                return null;
            }
            if (claims.containsKey(ALIAS_PREFIX + suffix) && !claims.containsKey(CASE_MERGE_PREFIX + legacyName)) {
                requireAbsentLegacyNetwork(world, parts[1]);
            }
            if (!isReady(world, uuid)) {
                return null;
            }
            return uuid;
        } catch (IOException | RuntimeException e) {
            if (REPORTED_REGISTRY_FAILURES.add(world)) {
                cpw.mods.fml.common.FMLLog.severe("Blood Magic historical ownership unavailable: %s", e.getMessage());
            }
            return null;
        }
    }

    static synchronized boolean isRegistered(World world, UUID uuid) {
        if (world == null || world.isRemote || world.provider.dimensionId != 0 || uuid == null) {
            return false;
        }

        try {
            Path registry = world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath();
            getRegistry(world, registry);

            return UUID_INDEX.get(world).containsKey(uuid);
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read soul network registration", e);
        }
    }

    static synchronized boolean isReady(World world, UUID uuid) {
        try {
            if (!isRegistered(world, uuid)) {
                return false;
            }

            String legacyName = UUID_INDEX.get(world).get(uuid);
            String key = legacyName.isEmpty() ? "native." + uuid : "owner." + legacyName.toLowerCase(Locale.ROOT);
            String expected = uuid + "|" + legacyName + "|committed";

            if (!expected.equals(REGISTRY_CACHE.get(world).getProperty(key))) {
                return false;
            }

            return getVerifiedNetwork(world, uuid) != null;
        } catch (RuntimeException e) {
            if (REPORTED_FAILURES.computeIfAbsent(world, ignored -> new HashSet<>()).add(uuid)) {
                cpw.mods.fml.common.FMLLog.severe("Blood Magic soul network %s unavailable: %s", uuid, e.getMessage());
            }
            return false;
        }
    }

    static synchronized LifeEssenceNetwork getVerifiedNetwork(World world, UUID uuid) {
        if (world == null || world.isRemote || world.provider.dimensionId != 0 || uuid == null) {
            throw new IllegalArgumentException("Invalid soul network identity");
        }

        try {
            Path registry = world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath();
            getRegistry(world, registry);

            String legacyName = UUID_INDEX.get(world).get(uuid);

            if (legacyName == null) {
                throw new IllegalStateException("Unresolved soul network UUID: " + uuid);
            }

            LifeEssenceNetwork network = getPrimaryNetwork(world, uuid, legacyName);
            verifyReconciliations(world, uuid, network);
            ensureProvenance(world, uuid, network);
            return network;
        } catch (IOException e) {
            throw new IllegalStateException("Unable to resolve soul network: " + uuid, e);
        }
    }

    private static LifeEssenceNetwork getPrimaryNetwork(World world, UUID uuid, String legacyName) throws IOException {
        return legacyName.isEmpty() ? getNativeNetwork(world, uuid) : getClaimedNetwork(world, legacyName);
    }

    static synchronized void recoverPendingMigrations(World world) {
        if (world.isRemote || world.provider.dimensionId != 0) {
            return;
        }

        try {
            Path registry = world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath();
            Properties claims = new Properties();
            claims.putAll(getRegistry(world, registry));

            for (String key : claims.stringPropertyNames()) {
                if (isMetadata(key) || isSecondary(key)) {
                    continue;
                }

                String[] parts = claims.getProperty(key).split("\\|", -1);

                if (!"pending".equals(parts[2]) && !"pending-empty".equals(parts[2])) {
                    continue;
                }

                UUID uuid = UUID.fromString(parts[0]);
                String legacyName = parts[1];
                String saveName = SoulNetworkHandler.getNetworkSaveName(uuid);
                try {
                    if (legacyName.isEmpty()) {
                        createNativeNetwork(world, uuid);
                    } else {
                        migrate(world, uuid, legacyName, saveName, "pending-empty".equals(parts[2]));
                    }
                } catch (RuntimeException e) {
                    cpw.mods.fml.common.FMLLog.severe(
                            "Unable to recover Blood Magic soul network for %s: %s",
                            legacyName,
                            e.getMessage());
                }
            }
            for (String key : claims.stringPropertyNames()) {
                if (!isMergeKey(key)) {
                    continue;
                }
                String[] parts = claims.getProperty(key).split("\\|", -1);
                if (parts[2].startsWith("pending:")) {
                    try {
                        reconcile(world, UUID.fromString(parts[0]), parts[1], Integer.parseInt(parts[2].split(":")[1]));
                    } catch (RuntimeException e) {
                        cpw.mods.fml.common.FMLLog.severe(
                                "Unable to recover Blood Magic reconciliation for %s: %s",
                                parts[1],
                                e.getMessage());
                    }
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read soul network migration registry", e);
        }
    }

    private static boolean validName(String name) {
        return name != null
                && (name.matches("[A-Za-z0-9_]{1,16}") || SoulNetworkIdentity.SHARED_NETWORK_NAME.equals(name));
    }

    private static boolean validReservedOwner(UUID uuid, String name) {
        return SoulNetworkIdentity.SHARED_NETWORK_UUID.equals(uuid)
                == SoulNetworkIdentity.SHARED_NETWORK_NAME.equals(name);
    }

    static synchronized void ensureSharedNetwork(World world) {
        if (world.isRemote || world.provider.dimensionId != 0) {
            return;
        }
        String name = SoulNetworkIdentity.SHARED_NETWORK_NAME;
        UUID uuid = SoulNetworkIdentity.SHARED_NETWORK_UUID;
        try {
            Path source = world.getSaveHandler().getMapFileFromName(name).toPath();
            requireExactFileName(source);
            Path registry = world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath();
            String claim = getRegistry(world, registry).getProperty("owner." + name.toLowerCase(Locale.ROOT));
            boolean emptyAllowed = claim == null ? Files.notExists(source) : claim.endsWith("|pending-empty");
            migrate(world, uuid, name, SoulNetworkHandler.getNetworkSaveName(uuid), emptyAllowed);
        } catch (IOException e) {
            throw new IllegalStateException("Unable to verify shared soul network", e);
        }
    }

    private static void requireExactFileName(Path path) throws IOException {
        Path directory = path.toAbsolutePath().getParent();
        String name = path.getFileName().toString();
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
            for (Path entry : entries) {
                String actual = entry.getFileName().toString();
                if (actual.equalsIgnoreCase(name) && !actual.equals(name)) {
                    throw new IOException("Ambiguous legacy network filename: " + actual);
                }
            }
        }
    }

    private static boolean matches(LifeEssenceNetwork network, NBTTagCompound data) {
        return network.getCurrentEssence() == data.getInteger("currentEssence")
                && network.getMaxEssence() == data.getInteger("maxEssence")
                && network.getMaxOrb() == data.getInteger("maxOrb");
    }

    private static void verifyPendingSource(World world, Path source, String legacyName, NBTTagCompound destination,
            boolean emptyAllowed) throws IOException {
        LifeEssenceNetwork legacy = SoulNetworkHandler.loadNetwork(world, legacyName);
        if (Files.notExists(source)) {
            if (!emptyAllowed || legacy != null || !matches(new LifeEssenceNetwork(legacyName), destination)) {
                throw new IOException("Missing source for pending migration: " + legacyName);
            }
            return;
        }
        if (emptyAllowed) {
            throw new IOException("Unexpected legacy source for pending empty claim: " + legacyName);
        }
        NBTTagCompound saved = readNetwork(source);
        if (legacy == null || !legacy.getMigratedFrom().isEmpty()
                || !legacy.getNetworkOwnerUuid().isEmpty()
                || !saved.getString("migratedFrom").isEmpty()
                || saved.hasKey("networkOwnerUuid")
                || !matches(legacy, saved)
                || !matches(legacy, destination)) {
            throw new IOException("Conflicting pending migration: " + legacyName);
        }
    }

    private static boolean isMergeKey(String key) {
        return key.startsWith(MERGE_PREFIX) || key.startsWith(CASE_MERGE_PREFIX);
    }

    private static boolean isSecondary(String key) {
        return key.startsWith(ALIAS_PREFIX) || key.startsWith(CASE_PREFIX) || isMergeKey(key);
    }

    private static void requirePresentExactFileName(Path path) throws IOException {
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(path.toAbsolutePath().getParent())) {
            for (Path entry : entries) {
                if (entry.getFileName().toString().equals(path.getFileName().toString())
                        && Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS)) {
                    return;
                }
            }
        }
        throw new IOException("Invalid soul network file: " + path);
    }

    private static void requireUnclaimedSource(World world, String name) throws IOException {
        Path directory = world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath().toAbsolutePath().getParent();
        String prefix = SoulNetworkHandler.NETWORK_PREFIX.toLowerCase(Locale.ROOT);
        Properties claims = getRegistry(world, world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath());
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
            for (Path entry : entries) {
                String file = entry.getFileName().toString().toLowerCase(Locale.ROOT);
                if (!file.startsWith(prefix) || !file.endsWith(".dat")) {
                    continue;
                }
                UUID uuid = SoulNetworkIdentity.parseNetworkUuid(file.substring(prefix.length(), file.length() - 4));
                if (uuid == null) {
                    continue;
                }
                NBTTagCompound saved = readNetwork(entry);
                String primary = saved.getString("migratedFrom");
                if (name.equalsIgnoreCase(primary) && (name.equals(primary) || !(uuid + "|" + primary + "|committed")
                        .equals(claims.getProperty("owner." + primary.toLowerCase(Locale.ROOT))))) {
                    throw new IOException("Conflicting legacy owner: " + name);
                }
                NBTTagCompound receipts = saved.getCompoundTag("reconciledLegacy");
                Set<String> receiptKeys = receipts.func_150296_c();
                for (String key : receiptKeys) {
                    String stored = receipts.getString(key);
                    String[] receipt = stored.split("\\|", -1);
                    if (receipt.length != 3 || (name.equalsIgnoreCase(receipt[1])
                            && (name.equals(receipt[1]) || !uuid.toString().equals(receipt[0])
                                    || !stored.equals(claims.getProperty(key))))) {
                        throw new IOException("Unverified soul network reconciliation: " + name);
                    }
                }
            }
        }
    }

    private static String historicalClaim(Properties claims, String suffix) {
        String claim = claims.getProperty("owner." + suffix);
        if (claim == null) {
            claim = claims.getProperty(ALIAS_PREFIX + suffix);
        }
        return claim == null ? claims.getProperty(MERGE_PREFIX + suffix) : claim;
    }

    private static boolean isCommitted(String status) {
        return "committed".equals(status) || status.startsWith("committed:");
    }

    static synchronized void claimCaseAlias(World world, UUID uuid, String name) {
        SoulNetworkHandler.requireServerThread();
        if (uuid == null || !validName(name)
                || !validReservedOwner(uuid, name)
                || SoulNetworkIdentity.SHARED_NETWORK_UUID.equals(uuid)) {
            throw new IllegalArgumentException("Invalid soul network ownership");
        }

        try {
            Path registry = world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath();
            Properties claims = new Properties();
            claims.putAll(getRegistry(world, registry));
            String suffix = name.toLowerCase(Locale.ROOT);
            String claim = historicalClaim(claims, suffix);
            if (claims.containsKey(CASE_MERGE_PREFIX + name)) {
                throw new IllegalStateException("Conflicting legacy owner: " + name);
            }
            if (claim == null) {
                throw new IllegalStateException("Missing verified historical owner: " + name);
            }
            String[] parts = claim.split("\\|", -1);
            if (!uuid.toString().equals(parts[0]) || !isCommitted(parts[2]) || !isReady(world, uuid)) {
                throw new IllegalStateException("Conflicting legacy owner: " + name);
            }
            if (name.equals(parts[1])) {
                return;
            }
            requireExactFileName(world.getSaveHandler().getMapFileFromName(parts[1]).toPath());
            if (claims.containsKey(ALIAS_PREFIX + suffix)) {
                requireAbsentLegacyNetwork(world, parts[1]);
            }
            String key = CASE_PREFIX + name;
            String expected = uuid + "|" + name + "|committed";
            if (!expected.equals(claims.getProperty(key))) {
                requireUnclaimedSource(world, name);
                claims.putAll(getRegistry(world, registry));
                claims.setProperty(key, expected);
                saveRegistry(world, registry, claims);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Unable to verify legacy alias: " + name, e);
        }
    }

    private static Map<UUID, Map<String, String>> buildMergeIndex(Properties claims) {
        Map<UUID, Map<String, String>> index = new HashMap<>();
        for (String key : claims.stringPropertyNames()) {
            if (isMergeKey(key)) {
                String claim = claims.getProperty(key);
                UUID uuid = UUID.fromString(claim.split("\\|", -1)[0]);
                index.computeIfAbsent(uuid, ignored -> new HashMap<>()).put(key, claim);
            }
        }
        return index;
    }

    private static void verifyReconciliations(World world, UUID uuid, LifeEssenceNetwork network) {
        verifyReconciliations(world, uuid, network, "");
        if (network.isReconciliationLocked()) {
            throw new IllegalStateException("Soul network reconciliation pending: " + uuid);
        }
    }

    private static void verifyReconciliations(World world, UUID uuid, LifeEssenceNetwork network, String ignoredKey) {
        Map<String, String> entries = MERGE_INDEX.get(world).getOrDefault(uuid, java.util.Collections.emptyMap());
        for (String key : network.getReconciliationKeys()) {
            if (!key.equals(ignoredKey)
                    && (!entries.containsKey(key) || !entries.get(key).equals(network.getReconciliation(key)))) {
                throw new IllegalStateException("Unverified soul network reconciliation: " + key);
            }
        }
        for (Map.Entry<String, String> entry : entries.entrySet()) {
            if (entry.getKey().equals(ignoredKey)) {
                continue;
            }
            String claim = entry.getValue();
            String[] parts = claim.split("\\|", -1);
            if (!isCommitted(parts[2]) || !claim.equals(network.getReconciliation(entry.getKey()))) {
                throw new IllegalStateException("Unverified soul network reconciliation: " + parts[1]);
            }
        }
    }

    private static int[] reconciliationValues(String status) {
        String[] parts = status.split(":", -1);
        if (parts.length != 8 || (!"pending".equals(parts[0]) && !"committed".equals(parts[0]))) {
            throw new IllegalArgumentException("Invalid soul network reconciliation");
        }
        int[] values = new int[7];
        for (int i = 0; i < values.length; i++) {
            values[i] = Integer.parseInt(parts[i + 1]);
            if (values[i] < 0 || !Integer.toString(values[i]).equals(parts[i + 1])) {
                throw new IllegalArgumentException("Invalid soul network reconciliation");
            }
        }
        if (values[0] > values[1] || (long) values[0] + values[4] > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Invalid soul network reconciliation credit");
        }
        return values;
    }

    private static String reconciliationStatus(int credit, LifeEssenceNetwork source, LifeEssenceNetwork target) {
        return "pending:" + credit
                + ":"
                + source.getCurrentEssence()
                + ":"
                + source.getMaxEssence()
                + ":"
                + source.getMaxOrb()
                + ":"
                + target.getCurrentEssence()
                + ":"
                + target.getMaxEssence()
                + ":"
                + target.getMaxOrb();
    }

    private static boolean matchesValues(LifeEssenceNetwork network, int lp, int capacity, int orb) {
        return network.getCurrentEssence() == lp && network.getMaxEssence() == capacity && network.getMaxOrb() == orb;
    }

    private static void saveNetwork(Path path, LifeEssenceNetwork network) throws IOException {
        NBTTagCompound data = new NBTTagCompound();
        network.writeToNBT(data);
        NBTTagCompound root = new NBTTagCompound();
        root.setTag("data", data);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        CompressedStreamTools.writeCompressed(root, bytes);
        writeAtomically(path, bytes.toByteArray());
    }

    static synchronized LifeEssenceNetwork reconcile(World world, UUID uuid, String name, int credit) {
        SoulNetworkHandler.requireServerThread();
        if (world == null || world.isRemote
                || world.provider.dimensionId != 0
                || uuid == null
                || !validName(name)
                || !validReservedOwner(uuid, name)
                || SoulNetworkIdentity.SHARED_NETWORK_UUID.equals(uuid)
                || credit < 0) {
            throw new IllegalArgumentException("Invalid soul network reconciliation");
        }

        try {
            Path registry = world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath();
            Properties claims = new Properties();
            claims.putAll(getRegistry(world, registry));
            if (!claims.equals(readRegistry(registry))) {
                throw new IOException("Ownership registry changed on disk; restart and verify before continuing");
            }
            String suffix = name.toLowerCase(Locale.ROOT);
            String baseClaim = historicalClaim(claims, suffix);
            boolean distinctCase = baseClaim != null && !name.equals(baseClaim.split("\\|", -1)[1]);
            if (distinctCase && !isCommitted(baseClaim.split("\\|", -1)[2])) {
                throw new IllegalStateException("Conflicting legacy owner: " + name);
            }
            String key = distinctCase ? CASE_MERGE_PREFIX + name : MERGE_PREFIX + suffix;
            String claim = claims.getProperty(key);
            String primary = UUID_INDEX.get(world).get(uuid);
            if (primary == null
                    || (!distinctCase
                            && (claims.containsKey("owner." + suffix) || claims.containsKey(ALIAS_PREFIX + suffix)))
                    || claims.containsKey(CASE_PREFIX + name)) {
                throw new IllegalStateException("Conflicting legacy owner: " + name);
            }
            String prefix = uuid + "|" + name + "|";
            if (claim != null && !claim.startsWith(prefix)) {
                throw new IllegalStateException("Conflicting legacy owner: " + name);
            }

            LifeEssenceNetwork target = getPrimaryNetwork(world, uuid, primary);
            verifyReconciliations(world, uuid, target, key);
            if (claim != null && isCommitted(claim.substring(prefix.length()))) {
                int[] values = reconciliationValues(claim.substring(prefix.length()));
                if (values[0] != credit || !claim.equals(target.getReconciliation(key))) {
                    throw new IllegalStateException("Conflicting soul network reconciliation: " + name);
                }
                return target;
            }

            String saveName = SoulNetworkHandler.getNetworkSaveName(uuid);
            Path destination = world.getSaveHandler().getMapFileFromName(saveName).toPath();
            Path source = world.getSaveHandler().getMapFileFromName(name).toPath();
            requirePresentExactFileName(source);
            if (distinctCase) {
                String baseName = baseClaim.split("\\|", -1)[1];
                Path baseSource = world.getSaveHandler().getMapFileFromName(baseName).toPath();
                requirePresentExactFileName(baseSource);
                if (Files.isSameFile(source, baseSource)) {
                    throw new IllegalStateException("Conflicting legacy owner: " + name);
                }
            }
            requireExactFileName(destination);
            if (claim == null) {
                requireUnclaimedSource(world, name);
            }
            NBTTagCompound savedSource = readNetwork(source);
            LifeEssenceNetwork legacy = SoulNetworkHandler.loadNetwork(world, name);
            if (legacy == null || !legacy.getMigratedFrom().isEmpty()
                    || !legacy.getNetworkOwnerUuid().isEmpty()
                    || !savedSource.getString("migratedFrom").isEmpty()
                    || savedSource.hasKey("networkOwnerUuid")
                    || !matches(legacy, savedSource)) {
                throw new IllegalStateException("Legacy network must be saved before reconciliation: " + name);
            }

            if (claim == null) {
                if (target.isReconciliationLocked() || !target.getReconciliation(key).isEmpty()) {
                    throw new IllegalStateException("Unverified soul network reconciliation: " + name);
                }
                String status = reconciliationStatus(credit, legacy, target);
                reconciliationValues(status);
                ensureProvenance(world, uuid, target);
                claims.putAll(getRegistry(world, registry));
                LifeEssenceNetwork disk = new LifeEssenceNetwork(saveName);
                NBTTagCompound savedTarget = readNetwork(destination);
                verifyProvenance(claims, uuid, savedTarget);
                disk.readFromNBT(savedTarget);
                verifyReconciliations(world, uuid, disk, key);
                if (!target.getMigratedFrom().equals(disk.getMigratedFrom())
                        || !disk.getReconciliation(key).isEmpty()) {
                    throw new IllegalStateException("Unverified UUID network: " + uuid);
                }
                saveNetwork(destination, target);
                target.setDirty(false);
                claim = prefix + status;
                claims.setProperty(key, claim);
                target.setReconciliationLocked(true);
                legacy.setReconciliationLocked(true);
                saveRegistry(world, registry, claims);
            }

            target.setReconciliationLocked(true);
            legacy.setReconciliationLocked(true);
            String status = claim.substring(prefix.length());
            int[] values = reconciliationValues(status);
            if (credit != values[0] || !matchesValues(legacy, values[1], values[2], values[3])) {
                throw new IllegalStateException("Conflicting pending reconciliation: " + name);
            }
            String committed = prefix + "committed" + status.substring("pending".length());
            LifeEssenceNetwork updated = new LifeEssenceNetwork(saveName);
            NBTTagCompound savedTarget = readNetwork(destination);
            verifyProvenance(claims, uuid, savedTarget);
            updated.readFromNBT(savedTarget);
            verifyReconciliations(world, uuid, updated, key);
            if (!updated.getMigratedFrom().equals(target.getMigratedFrom())) {
                throw new IllegalStateException("Unverified UUID network: " + uuid);
            }
            int lp = values[4] + credit;
            int capacity = Math.max(values[5], values[2]);
            int orb = Math.max(values[6], values[3]);

            if (updated.getReconciliation(key).isEmpty()) {
                if (!matchesValues(updated, values[4], values[5], values[6])
                        || !matchesValues(target, values[4], values[5], values[6])) {
                    throw new IllegalStateException("Conflicting pending reconciliation: " + name);
                }
                updated.setCurrentEssence(lp);
                updated.setMaxEssence(capacity);
                updated.setMaxOrb(orb);
                updated.recordReconciliation(key, committed);
                updated.setNetworkOwnerUuid(uuid);
                saveNetwork(destination, updated);
            } else
                if (!committed.equals(updated.getReconciliation(key)) || !matchesValues(updated, lp, capacity, orb)) {
                    throw new IllegalStateException("Conflicting pending reconciliation: " + name);
                }

            NBTTagCompound tag = new NBTTagCompound();
            updated.writeToNBT(tag);
            target.readFromNBT(tag);
            target.setDirty(false);
            claims.setProperty(key, committed);
            saveRegistry(world, registry, claims);
            target.setReconciliationLocked(false);
            legacy.setReconciliationLocked(false);
            legacy.retireTo(target);
            ensureProvenance(world, uuid, target);
            return target;
        } catch (IOException e) {
            throw new IllegalStateException("Unable to reconcile soul network: " + name, e);
        }
    }

    private static void validateSecondaryClaims(Properties claims, Set<UUID> committedOwners) throws IOException {
        Set<UUID> pending = new HashSet<>();
        for (String key : claims.stringPropertyNames()) {
            if (!isMergeKey(key) && !key.startsWith(CASE_PREFIX)) {
                continue;
            }
            try {
                String[] parts = claims.getProperty(key).split("\\|", -1);
                if (parts.length != 3 || !validName(parts[1])) {
                    throw new IllegalArgumentException();
                }
                UUID uuid = UUID.fromString(parts[0]);
                String suffix = parts[1].toLowerCase(Locale.ROOT);
                if (!uuid.toString().equals(parts[0]) || !committedOwners.contains(uuid)
                        || !validReservedOwner(uuid, parts[1])
                        || SoulNetworkIdentity.SHARED_NETWORK_UUID.equals(uuid)) {
                    throw new IllegalArgumentException();
                }
                if (isMergeKey(key)) {
                    if (key.startsWith(CASE_MERGE_PREFIX)) {
                        String base = historicalClaim(claims, suffix);
                        if (!key.equals(CASE_MERGE_PREFIX + parts[1]) || base == null
                                || parts[1].equals(base.split("\\|", -1)[1])
                                || !isCommitted(base.split("\\|", -1)[2])
                                || claims.containsKey(CASE_PREFIX + parts[1])) {
                            throw new IllegalArgumentException();
                        }
                    } else if (!key.equals(MERGE_PREFIX + suffix) || claims.containsKey("owner." + suffix)
                            || claims.containsKey(ALIAS_PREFIX + suffix)) {
                                throw new IllegalArgumentException();
                            }
                    reconciliationValues(parts[2]);
                    if (!isCommitted(parts[2]) && !pending.add(uuid)) {
                        throw new IllegalArgumentException();
                    }
                } else {
                    String base = historicalClaim(claims, suffix);
                    if (base == null || !key.equals(CASE_PREFIX + parts[1]) || !"committed".equals(parts[2])) {
                        throw new IllegalArgumentException();
                    }
                    String[] original = base.split("\\|", -1);
                    if (!parts[0].equals(original[0]) || parts[1].equals(original[1]) || !isCommitted(original[2])) {
                        throw new IllegalArgumentException();
                    }
                }
            } catch (RuntimeException e) {
                throw new IOException("Invalid soul network reconciliation claim: " + key, e);
            }
        }
    }

    private static boolean validProvenance(Properties claims, UUID uuid, String value) {
        return uuid.toString().equals(value) || (value.isEmpty() && !claims.containsKey(PROVENANCE_PREFIX + uuid));
    }

    private static void verifyProvenance(Properties claims, UUID uuid, NBTTagCompound data) throws IOException {
        String value = data.getString("networkOwnerUuid");
        if ((data.hasKey("networkOwnerUuid") && value.isEmpty()) || !validProvenance(claims, uuid, value)) {
            throw new IOException("Conflicting soul network UUID: " + uuid);
        }
    }

    private static void ensureProvenance(World world, UUID uuid, LifeEssenceNetwork network) throws IOException {
        Path registry = world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath();
        Properties cached = getRegistry(world, registry);
        String key = PROVENANCE_PREFIX + uuid;
        if (!validProvenance(cached, uuid, network.getNetworkOwnerUuid())) {
            throw new IOException("Conflicting soul network UUID: " + uuid);
        }
        if (cached.containsKey(key)) {
            return;
        }
        Properties claims = new Properties();
        claims.putAll(cached);
        if (!claims.equals(readRegistry(registry))) {
            throw new IOException("Ownership registry changed on disk; restart and verify before continuing");
        }
        String saveName = SoulNetworkHandler.getNetworkSaveName(uuid);
        Path destination = world.getSaveHandler().getMapFileFromName(saveName).toPath();
        requireExactFileName(destination);
        NBTTagCompound saved = readNetwork(destination);
        verifyProvenance(claims, uuid, saved);
        LifeEssenceNetwork disk = new LifeEssenceNetwork(saveName);
        disk.readFromNBT(saved);
        verifyReconciliations(world, uuid, disk);
        if (!network.getMigratedFrom().equals(disk.getMigratedFrom()) || !matches(network, saved)
                || (!network.getNetworkOwnerUuid().isEmpty()
                        && !network.getNetworkOwnerUuid().equals(disk.getNetworkOwnerUuid()))) {
            throw new IOException("Unverified UUID network: " + uuid);
        }
        if (disk.getNetworkOwnerUuid().isEmpty()) {
            disk.setNetworkOwnerUuid(uuid);
            saveNetwork(destination, disk);
        }
        network.setNetworkOwnerUuid(uuid);
        claims.setProperty(key, uuid.toString());
        saveRegistry(world, registry, claims);
    }

    static synchronized java.util.List<String> getRegistrationDetails(World world, UUID uuid) {
        SoulNetworkHandler.requireServerThread();
        try {
            Path registry = world.getSaveHandler().getMapFileFromName(REGISTRY_NAME).toPath();
            Properties claims = getRegistry(world, registry);
            java.util.List<String> details = new java.util.ArrayList<>();
            for (String key : claims.stringPropertyNames()) {
                String claim = claims.getProperty(key);
                if (key.equals(PROVENANCE_PREFIX + uuid) || claim.startsWith(uuid + "|")) {
                    details.add(key + "=" + claim);
                }
            }
            java.util.Collections.sort(details);
            return details;
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read soul network registration", e);
        }
    }

    private static boolean isMetadata(String key) {
        return VERSION.equals(key) || ONBOARDING.equals(key) || key.startsWith(PROVENANCE_PREFIX);
    }

    private static Map<UUID, String> buildUuidIndex(Properties claims) {
        Map<UUID, String> index = new HashMap<>();

        for (String key : claims.stringPropertyNames()) {
            if (isMetadata(key) || isSecondary(key)) {
                continue;
            }

            String[] parts = claims.getProperty(key).split("\\|", -1);
            UUID uuid = UUID.fromString(parts[0]);

            if (index.put(uuid, parts[1]) != null) {
                throw new IllegalStateException("Conflicting soul network UUID: " + uuid);
            }
        }

        return index;
    }

    private static Properties getRegistry(World world, Path path) throws IOException {
        Properties cached = REGISTRY_CACHE.get(world);

        if (cached == null) {
            cached = readRegistry(path);
            UUID_INDEX.put(world, buildUuidIndex(cached));
            MERGE_INDEX.put(world, buildMergeIndex(cached));
            REGISTRY_CACHE.put(world, cached);
        }

        return cached;
    }

    private static void saveRegistry(World world, Path path, Properties claims) throws IOException {
        Properties copy = new Properties();
        copy.putAll(claims);
        validateRegistry(copy);
        Map<UUID, String> index = buildUuidIndex(copy);

        Properties cached = REGISTRY_CACHE.get(world);
        if (cached == null || !cached.equals(readRegistry(path))) {
            throw new IOException("Ownership registry changed on disk; restart and verify before continuing");
        }
        writeRegistry(path, copy);

        UUID_INDEX.put(world, index);
        MERGE_INDEX.put(world, buildMergeIndex(copy));
        REGISTRY_CACHE.put(world, copy);
    }

    static synchronized void clearCache(World world) {
        REGISTRY_CACHE.remove(world);
        UUID_INDEX.remove(world);
        MERGE_INDEX.remove(world);
        VALIDATED_NETWORKS.remove(world);
        REPORTED_FAILURES.remove(world);
        REPORTED_REGISTRY_FAILURES.remove(world);
    }

    private static Properties uniqueProperties() {
        return new Properties() {

            @Override
            public synchronized Object put(Object key, Object value) {
                if (containsKey(key)) {
                    throw new IllegalArgumentException("Duplicate ownership registry key: " + key);
                }
                return super.put(key, value);
            }
        };
    }

    private static Properties readRegistry(Path path) throws IOException {
        Properties claims = uniqueProperties();

        requireExactFileName(path);

        if (Files.notExists(path)) {
            Path directory = path.toAbsolutePath().getParent();
            String prefix = SoulNetworkHandler.NETWORK_PREFIX.toLowerCase(Locale.ROOT);
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
                for (Path entry : entries) {
                    String name = entry.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (name.startsWith(prefix) && name.endsWith(".dat")) {
                        throw new IOException("Missing ownership registry while UUID networks exist");
                    }
                }
            }

            claims.setProperty(VERSION, "1");
            return claims;
        }

        if (!Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Invalid ownership registry file: " + path);
        }

        try (InputStream input = Files.newInputStream(path)) {
            claims.load(input);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid ownership registry: " + path, e);
        }

        validateRegistry(claims);
        return claims;
    }

    private static void validateRegistry(Properties claims) throws IOException {
        if (!"1".equals(claims.getProperty(VERSION))) {
            throw new IOException("Invalid soul network migration registry");
        }

        String onboarding = claims.getProperty(ONBOARDING, VERIFIED);
        if (!AUTOMATIC.equals(onboarding) && !VERIFIED.equals(onboarding)) {
            throw new IOException("Invalid soul network onboarding policy");
        }

        Set<UUID> owners = new HashSet<>();
        Set<UUID> committedOwners = new HashSet<>();
        Set<UUID> aliasOwners = new HashSet<>();

        for (String key : claims.stringPropertyNames()) {
            if (isMetadata(key) || isMergeKey(key) || key.startsWith(CASE_PREFIX)) {
                continue;
            }

            String[] parts = claims.getProperty(key).split("\\|", -1);

            if (parts.length != 3 || (!"pending".equals(parts[2]) && !"pending-empty".equals(parts[2])
                    && !"committed".equals(parts[2]))) {
                throw new IOException("Invalid soul network migration claim: " + key);
            }

            boolean nativeClaim = parts[1].isEmpty();
            boolean alias = key.startsWith(ALIAS_PREFIX);
            String suffix = parts[1].toLowerCase(Locale.ROOT);

            if (alias) {
                if (!validName(parts[1]) || !key.equals(ALIAS_PREFIX + suffix)
                        || claims.containsKey("owner." + suffix)
                        || !"committed".equals(parts[2])
                        || SoulNetworkIdentity.SHARED_NETWORK_NAME.equals(parts[1])) {
                    throw new IOException("Invalid soul network alias: " + key);
                }
            } else if (nativeClaim ? !key.equals("native." + parts[0]) || "pending-empty".equals(parts[2])
                    : !validName(parts[1]) || !key.equals("owner." + suffix)) {
                        throw new IOException("Invalid soul network migration claim: " + key);
                    }

            UUID uuid;
            try {
                uuid = UUID.fromString(parts[0]);
            } catch (IllegalArgumentException e) {
                throw new IOException("Invalid UUID in ownership registry: " + key, e);
            }

            if (!uuid.toString().equals(parts[0]) || !validReservedOwner(uuid, parts[1])) {
                throw new IOException("Conflicting soul network migration claim: " + key);
            }

            if (alias) {
                aliasOwners.add(uuid);
            } else {
                if (!owners.add(uuid)) {
                    throw new IOException("Conflicting soul network migration claim: " + key);
                }
                if ("committed".equals(parts[2])) {
                    committedOwners.add(uuid);
                }
            }
        }

        for (String key : claims.stringPropertyNames()) {
            if (key.startsWith(PROVENANCE_PREFIX)) {
                String value = claims.getProperty(key);
                UUID uuid;
                try {
                    uuid = UUID.fromString(value);
                } catch (IllegalArgumentException e) {
                    throw new IOException("Invalid soul network provenance: " + key, e);
                }
                if (!uuid.toString().equals(value) || !key.equals(PROVENANCE_PREFIX + value)
                        || !committedOwners.contains(uuid)) {
                    throw new IOException("Invalid soul network provenance: " + key);
                }
            }
        }

        validateSecondaryClaims(claims, committedOwners);

        if (!committedOwners.containsAll(aliasOwners)) {
            throw new IOException("Soul network alias has no committed primary owner");
        }
    }

    private static NBTTagCompound readNetwork(Path path) throws IOException {
        if (!Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Invalid soul network file: " + path);
        }
        try (InputStream input = Files.newInputStream(path)) {
            NBTTagCompound root = CompressedStreamTools.readCompressed(input);

            if (!root.hasKey("data", 10)) {
                throw new IOException("Invalid soul network: " + path);
            }

            NBTTagCompound data = root.getCompoundTag("data");

            if (!data.hasKey("currentEssence", 3) || !data.hasKey("maxEssence", 3)
                    || !data.hasKey("maxOrb", 3)
                    || (data.hasKey("migratedFrom") && !data.hasKey("migratedFrom", 8))
                    || (data.hasKey("reconciledLegacy") && !data.hasKey("reconciledLegacy", 10))
                    || (data.hasKey("networkOwnerUuid") && !data.hasKey("networkOwnerUuid", 8))) {
                throw new IOException("Incomplete soul network: " + path);
            }

            return data;
        }
    }

    private static void writeRegistry(Path path, Properties claims) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        claims.store(bytes, null);
        writeAtomically(path, bytes.toByteArray());
    }

    private static void writeAtomically(Path path, byte[] data) throws IOException {
        Path temporary = Files.createTempFile(path.toAbsolutePath().getParent(), "bloodmagic-", ".tmp");

        try {
            try (FileOutputStream output = new FileOutputStream(temporary.toFile())) {
                output.write(data);
                output.getFD().sync();
            }

            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
