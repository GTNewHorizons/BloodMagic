package WayofTime.alchemicalWizardry.api.soulNetwork;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.world.WorldEvent;

import WayofTime.alchemicalWizardry.api.event.AddToNetworkEvent;
import WayofTime.alchemicalWizardry.api.event.ItemBindEvent;
import WayofTime.alchemicalWizardry.api.event.ItemDrainInContainerEvent;
import WayofTime.alchemicalWizardry.api.event.ItemDrainNetworkEvent;
import WayofTime.alchemicalWizardry.api.items.interfaces.IBindable;
import WayofTime.alchemicalWizardry.api.items.interfaces.IBloodOrb;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.Event;
import cpw.mods.fml.common.eventhandler.Event.Result;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedInEvent;

public class SoulNetworkHandler {

    private static volatile Thread serverThread;

    public static boolean isServerThread() {
        return Thread.currentThread() == serverThread;
    }

    static void requireServerThread() {
        if (!isServerThread()) {
            throw new IllegalStateException("Soul network migration must run on the server thread");
        }
    }

    public static final class WorldLifecycle {

        @SubscribeEvent
        public void onServerTick(cpw.mods.fml.common.gameevent.TickEvent.ServerTickEvent event) {
            serverThread = Thread.currentThread();
        }

        @SubscribeEvent
        public void onWorldLoad(WorldEvent.Load event) {
            if (!event.world.isRemote && event.world.provider.dimensionId == 0) {
                serverThread = Thread.currentThread();
                try {
                    SoulNetworkMigration.initializeOnboarding(event.world);
                    SoulNetworkMigration.recoverPendingMigrations(event.world);
                    SoulNetworkMigration.ensureSharedNetwork(event.world);
                    SoulNetworkMigration.importVerifiedOwners(event.world);
                } catch (RuntimeException e) {
                    cpw.mods.fml.common.FMLLog
                            .severe("Blood Magic soul network initialization failed: %s", e.getMessage());
                }
            }
        }

        @SubscribeEvent
        public void onPlayerLogin(PlayerLoggedInEvent event) {
            if (event.player instanceof EntityPlayerMP player && !(player instanceof FakePlayer)
                    && !player.worldObj.isRemote
                    && isServerThread()) {
                MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
                if (server != null && server.worldServers != null && server.worldServers.length > 0) {
                    SoulNetworkMigration
                            .onboardPlayer(server.worldServers[0], SoulNetworkIdentity.getPlayerUuid(player));
                }
            }
        }

        @SubscribeEvent
        public void onWorldUnload(WorldEvent.Unload event) {
            if (!event.world.isRemote) {
                SoulNetworkMigration.clearCache(event.world);
            }
        }
    }

    static final String NETWORK_PREFIX = "BloodMagic_UUID_";

    static String getNetworkSaveName(UUID ownerUuid) {
        return NETWORK_PREFIX + ownerUuid.toString();
    }

    @Deprecated
    public static LifeEssenceNetwork getNetwork(World world, String ownerName) {
        requireServerThread();
        world = getOverworld(world);
        UUID uuid = SoulNetworkIdentity.resolveNetworkKey(ownerName);
        if (uuid == null || !SoulNetworkMigration.isReady(world, uuid)) {
            throw new IllegalStateException("Unresolved legacy soul network: " + ownerName);
        }
        return getNetwork(world, uuid);
    }

    public static boolean isNetworkRegistered(UUID ownerUuid) {
        if (!isServerThread()) {
            return false;
        }

        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();

        if (server == null || server.worldServers == null || server.worldServers.length == 0) {
            return false;
        }

        return SoulNetworkMigration.isRegistered(server.worldServers[0], ownerUuid);
    }

    public static boolean isNetworkReady(UUID ownerUuid) {
        if (!isServerThread()) {
            return false;
        }

        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();

        if (server == null || server.worldServers == null || server.worldServers.length == 0) {
            return false;
        }

        return SoulNetworkMigration.isReady(server.worldServers[0], ownerUuid);
    }

    public static LifeEssenceNetwork getNetwork(World world, UUID ownerUuid) {
        requireServerThread();
        if (ownerUuid == null) {
            throw new IllegalArgumentException("Invalid soul network UUID");
        }

        return SoulNetworkMigration.getVerifiedNetwork(getOverworld(world), ownerUuid);
    }

    private static World getOverworld(World world) {
        if (world == null || world.isRemote) {
            throw new IllegalArgumentException("Invalid soul network world");
        }
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server == null || server.worldServers == null
                || server.worldServers.length == 0
                || server.worldServers[0] == null
                || server.worldServers[0].isRemote
                || server.worldServers[0].provider.dimensionId != 0) {
            throw new IllegalStateException("Soul network world unavailable");
        }
        if (world != server.worldServers[0]
                && net.minecraftforge.common.DimensionManager.getWorld(world.provider.dimensionId) != world) {
            throw new IllegalArgumentException("Invalid soul network world");
        }
        return server.worldServers[0];
    }

    static LifeEssenceNetwork migrateNetwork(World world, UUID ownerUuid, String legacyName) {
        if (ownerUuid == null) {
            throw new IllegalArgumentException("Invalid soul network UUID");
        }

        return SoulNetworkMigration.migrate(world, ownerUuid, legacyName, getNetworkSaveName(ownerUuid));
    }

    static LifeEssenceNetwork loadNetwork(World world, String saveName) {
        return (LifeEssenceNetwork) world.loadItemData(LifeEssenceNetwork.class, saveName);
    }

    public static boolean syphonFromNetworkWhileInContainer(ItemStack ist, int damageToBeDone) {
        UUID ownerUuid = IBindable.resolveOwnerUuid(ist);

        if (!isNetworkReady(ownerUuid) || damageToBeDone < 0) {
            return false;
        }

        ItemDrainInContainerEvent event = new ItemDrainInContainerEvent(ist, ownerUuid, damageToBeDone);

        if (MinecraftForge.EVENT_BUS.post(event) || event.getResult() == Result.DENY) {
            return false;
        }
        event.ownerUuid = SoulNetworkIdentity.resolveEventOwner(ownerUuid, event.ownerUuid, event.ownerNetwork);
        if (!isNetworkReady(event.ownerUuid) || event.drainAmount < 0) {
            return false;
        }

        return syphonFromNetwork(event.ownerUuid, event.drainAmount) >= damageToBeDone;
    }

    /**
     * @deprecated Use {@link #getMaxEssence(String ownerName)} to get maximum soul network capacity
     */
    @Deprecated
    public static int getCurrentMaxOrb(String ownerName) {
        return getCurrentMaxOrb(SoulNetworkIdentity.resolveNetworkKey(ownerName));
    }

    public static int getCurrentMaxOrb(UUID ownerUuid) {
        if (!isNetworkReady(ownerUuid)) {
            return 0;
        }

        MinecraftServer mcServer = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (mcServer == null) {
            return 0;
        }

        World world = mcServer.worldServers[0];
        LifeEssenceNetwork data = getNetwork(world, ownerUuid);

        return data.getMaxOrb();
    }

    @Deprecated
    public static int getMaxEssence(String ownerName) {
        return getMaxEssence(SoulNetworkIdentity.resolveNetworkKey(ownerName));
    }

    public static int getMaxEssence(UUID ownerUuid) {
        if (!isNetworkReady(ownerUuid)) {
            return 0;
        }

        MinecraftServer mcServer = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (mcServer == null) {
            return 0;
        }

        World world = mcServer.worldServers[0];
        LifeEssenceNetwork data = getNetwork(world, ownerUuid);

        return data.getMaxEssence();
    }

    /**
     * @deprecated Use {@link #setMaxEssenceToMax(String ownerName, int maxEssence)} to set maximum soul network
     *             capacity
     */
    @Deprecated
    public static void setMaxOrbToMax(String ownerName, int maxOrb) {
        setMaxOrbToMax(SoulNetworkIdentity.resolveNetworkKey(ownerName), maxOrb);
    }

    public static void setMaxOrbToMax(UUID ownerUuid, int maxOrb) {
        if (!isNetworkReady(ownerUuid)) {
            return;
        }

        MinecraftServer mcServer = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (mcServer == null) {
            return;
        }

        World world = mcServer.worldServers[0];
        LifeEssenceNetwork data = getNetwork(world, ownerUuid);

        data.setMaxOrb(Math.max(maxOrb, data.getMaxOrb()));
        data.markDirty();
    }

    @Deprecated
    public static void setMaxEssenceToMax(String ownerName, int maxEssence) {
        setMaxEssenceToMax(SoulNetworkIdentity.resolveNetworkKey(ownerName), maxEssence);
    }

    public static void setMaxEssenceToMax(UUID ownerUuid, int maxEssence) {
        if (!isNetworkReady(ownerUuid)) {
            return;
        }

        MinecraftServer mcServer = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (mcServer == null) {
            return;
        }

        World world = mcServer.worldServers[0];
        LifeEssenceNetwork data = getNetwork(world, ownerUuid);

        data.setMaxEssence(Math.max(maxEssence, data.getMaxEssence()));
        data.markDirty();
    }

    /**
     * @deprecated Use {@link #getMaxEssence(String ownerName)} to get maximum soul network capacity
     */
    @Deprecated
    public static int getMaximumForOrbTier(int maxOrb) {
        return switch (maxOrb) {
            case 1 -> 5000;
            case 2 -> 25000;
            case 3 -> 150000;
            case 4 -> 1000000;
            case 5 -> 10000000;
            case 6 -> 30000000;
            default -> 1;
        };
    }

    public static int syphonFromNetwork(ItemStack ist, int damageToBeDone) {
        return syphonFromNetwork(IBindable.resolveOwnerUuid(ist), damageToBeDone);
    }

    @Deprecated
    public static int syphonFromNetwork(String ownerName, int damageToBeDone) {
        return syphonFromNetwork(SoulNetworkIdentity.resolveNetworkKey(ownerName), damageToBeDone);
    }

    public static int syphonFromNetwork(UUID ownerUuid, int damageToBeDone) {
        if (damageToBeDone < 0 || !isNetworkReady(ownerUuid)) {
            return 0;
        }

        MinecraftServer mcServer = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (mcServer == null || mcServer.worldServers.length == 0) {
            return 0;
        }

        World world = mcServer.worldServers[0];
        LifeEssenceNetwork data = getNetwork(world, ownerUuid);

        if (data.getCurrentEssence() >= damageToBeDone) {
            data.setCurrentEssence(data.getCurrentEssence() - damageToBeDone);
            data.markDirty();
            return damageToBeDone;
        }

        return 0;
    }

    /**
     * Master method used to syphon from the player's network, and will damage them accordingly if they do not have
     * enough LP. Does not drain on the client side.
     *
     * @param ist    Owned itemStack
     * @param player Player using the item
     * @param drain  The amount of LP to drain
     * @return True if the action should be executed and false if it should not. Always returns false if client-sided.
     */
    public static boolean syphonAndDamageFromNetwork(ItemStack ist, EntityPlayer player, int drain) {
        if (player.worldObj.isRemote || drain < 0) {
            return false;
        }

        UUID ownerUuid = IBindable.migrateOwner(ist);

        if (!isNetworkReady(ownerUuid)) {
            return false;
        }

        ItemDrainNetworkEvent event = new ItemDrainNetworkEvent(player, ownerUuid, ist, drain);

        if (MinecraftForge.EVENT_BUS.post(event)) {
            return false;
        }
        event.ownerUuid = SoulNetworkIdentity.resolveEventOwner(ownerUuid, event.ownerUuid, event.ownerNetwork);
        if (!isNetworkReady(event.ownerUuid) || event.drainAmount < 0) {
            return false;
        }

        int drainAmount = syphonFromNetwork(event.ownerUuid, event.drainAmount);

        if (drainAmount == 0 || event.shouldDamage) {
            hurtPlayer(player, event.damageAmount);
        }

        return event.getResult() != Event.Result.DENY;
    }

    @Deprecated
    public static boolean syphonAndDamageFromNetwork(String ownerName, EntityPlayer player, int damageToBeDone) {
        return syphonAndDamageFromNetwork(SoulNetworkIdentity.resolveNetworkKey(ownerName), player, damageToBeDone);
    }

    public static boolean syphonAndDamageFromNetwork(UUID ownerUuid, EntityPlayer player, int damageToBeDone) {
        if (damageToBeDone < 0 || !isNetworkReady(ownerUuid)) {
            return false;
        }

        if (player.worldObj.isRemote) {
            return false;
        }

        World world = player.worldObj;
        world.playSoundEffect(
                (float) player.posX + 0.5F,
                (float) player.posY + 0.5F,
                (float) player.posZ + 0.5F,
                "random.fizz",
                0.5F,
                2.6F + (world.rand.nextFloat() - world.rand.nextFloat()) * 0.8F);

        int amount = SoulNetworkHandler.syphonFromNetwork(ownerUuid, damageToBeDone);

        hurtPlayer(player, damageToBeDone - amount);

        return true;
    }

    public static boolean canSyphonFromOnlyNetwork(ItemStack ist, int damageToBeDone) {
        return canSyphonFromOnlyNetwork(IBindable.resolveOwnerUuid(ist), damageToBeDone);
    }

    @Deprecated
    public static boolean canSyphonFromOnlyNetwork(String ownerName, int damageToBeDone) {
        return canSyphonFromOnlyNetwork(SoulNetworkIdentity.resolveNetworkKey(ownerName), damageToBeDone);
    }

    public static boolean canSyphonFromOnlyNetwork(UUID ownerUuid, int damageToBeDone) {
        if (damageToBeDone < 0 || !isNetworkReady(ownerUuid)) {
            return false;
        }

        MinecraftServer mcServer = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (mcServer == null) {
            return false;
        }

        World world = mcServer.worldServers[0];
        LifeEssenceNetwork data = getNetwork(world, ownerUuid);

        return data.getCurrentEssence() >= damageToBeDone;
    }

    @Deprecated
    public static int getCurrentEssence(String ownerName) {
        return getCurrentEssence(SoulNetworkIdentity.resolveNetworkKey(ownerName));
    }

    public static int getCurrentEssence(UUID ownerUuid) {
        if (!isNetworkReady(ownerUuid)) {
            return 0;
        }

        MinecraftServer mcServer = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (mcServer == null) {
            return 0;
        }

        World world = mcServer.worldServers[0];
        LifeEssenceNetwork data = getNetwork(world, ownerUuid);

        return data.getCurrentEssence();
    }

    @Deprecated
    public static void setCurrentEssence(String ownerName, int essence) {
        setCurrentEssence(SoulNetworkIdentity.resolveNetworkKey(ownerName), essence);
    }

    public static void setCurrentEssence(UUID ownerUuid, int essence) {
        if (!isNetworkReady(ownerUuid)) {
            return;
        }

        MinecraftServer mcServer = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (mcServer == null) {
            return;
        }

        World world = mcServer.worldServers[0];
        LifeEssenceNetwork data = getNetwork(world, ownerUuid);

        data.setCurrentEssence(essence);
        data.markDirty();
    }

    /**
     * A method to add to an owner's network up to a maximum value.
     *
     * @return amount added to the network
     */
    @Deprecated
    public static int addCurrentEssenceToMaximum(String ownerName, int addedEssence, int maximum) {
        return addCurrentEssenceToMaximum(SoulNetworkIdentity.resolveNetworkKey(ownerName), addedEssence, maximum);
    }

    public static int addCurrentEssenceToMaximum(UUID ownerUuid, int addedEssence, int maximum) {
        if (addedEssence < 0 || maximum < 0 || !isNetworkReady(ownerUuid)) {
            return 0;
        }

        AddToNetworkEvent event = new AddToNetworkEvent(ownerUuid, addedEssence, maximum);

        if (MinecraftForge.EVENT_BUS.post(event) || event.getResult() == Result.DENY) {
            return 0;
        }

        MinecraftServer mcServer = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (mcServer == null) {
            return 0;
        }

        World world = mcServer.worldServers[0];
        event.ownerUuid = SoulNetworkIdentity.resolveEventOwner(ownerUuid, event.ownerUuid, event.ownerNetwork);
        if (event.addedAmount < 0 || event.maximum < 0 || !isNetworkReady(event.ownerUuid)) {
            return 0;
        }

        LifeEssenceNetwork data = getNetwork(world, event.ownerUuid);

        int currEss = data.getCurrentEssence();

        if (currEss >= event.maximum) {
            return 0;
        }

        int newEss = (int) Math.min(Integer.MAX_VALUE, Math.min(event.maximum, (long) currEss + event.addedAmount));
        data.setCurrentEssence(newEss);
        data.markDirty();
        return newEss - currEss;
    }

    public static void hurtPlayer(EntityPlayer user, int energySyphoned) {
        if (energySyphoned < 100 && energySyphoned > 0) {
            if (!user.capabilities.isCreativeMode) {
                user.setHealth((user.getHealth() - 1));

                if (user.getHealth() <= 0.0005f) {
                    user.onDeath(DamageSource.generic);
                }
            }
        } else if (energySyphoned >= 100) {
            if (!user.capabilities.isCreativeMode) {
                for (int i = 0; i < ((energySyphoned + 99) / 100); i++) {
                    user.setHealth((user.getHealth() - 1));

                    if (user.getHealth() <= 0.0005f) {
                        user.onDeath(DamageSource.generic);
                        break;
                    }
                }
            }
        }
    }

    public static void hurtPlayer(EntityPlayer user, float damage) {
        if (!user.capabilities.isCreativeMode) {
            user.setHealth((user.getHealth() - damage));

            if (user.getHealth() <= 0.0005f) {
                user.onDeath(DamageSource.generic);
            }
        }
    }

    public static void checkAndSetItemOwner(ItemStack item, EntityPlayer player) {
        checkAndSetItemPlayer(item, player);
    }

    public static boolean checkAndSetItemPlayer(ItemStack item, EntityPlayer player) {
        if (player.worldObj.isRemote) {
            return IBindable.hasOwner(item);
        }

        UUID playerUuid = SoulNetworkIdentity.getPlayerUuid(player);

        if (IBindable.hasOwner(item)) {
            UUID ownerUuid = IBindable.migrateOwner(item);

            if (!isNetworkReady(ownerUuid)) {
                return false;
            }

            if (ownerUuid.equals(playerUuid)) {
                String displayName = player.getGameProfile().getName();

                if (displayName != null && !displayName.isEmpty()) {
                    IBindable.getTag(item).setString("ownerDisplayName", displayName);
                }

                if (item.getItem() instanceof IBloodOrb orb) {
                    setMaxEssenceToMax(ownerUuid, orb.getMaxEssence());
                }
            }

            return true;
        }

        if (!isNetworkReady(playerUuid)) {
            return false;
        }

        ItemBindEvent event = new ItemBindEvent(player, playerUuid, item);

        if (MinecraftForge.EVENT_BUS.post(event)) {
            return false;
        }
        event.ownerUuid = SoulNetworkIdentity.resolveEventOwner(playerUuid, event.ownerUuid, event.key);
        if (!isNetworkReady(event.ownerUuid)) {
            return false;
        }

        EntityPlayer owner = getPlayerForUuid(event.ownerUuid);
        String displayName = owner == null ? "" : owner.getGameProfile().getName();

        IBindable.setItemOwner(item, event.ownerUuid, displayName);

        if (playerUuid.equals(event.ownerUuid) && item.getItem() instanceof IBloodOrb orb) {
            setMaxEssenceToMax(event.ownerUuid, orb.getMaxEssence());
        }

        return true;
    }

    @Deprecated
    public static void checkAndSetItemOwner(ItemStack item, String ownerName) {
        IBindable.checkAndSetItemOwner(item, ownerName);
    }

    public static String getUsername(EntityPlayer player) {
        return player.getCommandSenderName();
    }

    public static EntityPlayer getPlayerForUsername(String str) {
        MinecraftServer mcServer = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (mcServer == null) {
            return null;
        }
        return mcServer.getConfigurationManager().func_152612_a(str);
    }

    public static EntityPlayer getPlayerForUuid(UUID ownerUuid) {
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();

        if (!isServerThread() || ownerUuid == null || server == null || server.getConfigurationManager() == null) {
            return null;
        }

        for (Object entry : server.getConfigurationManager().playerEntityList) {
            if (entry instanceof EntityPlayer player && ownerUuid.equals(SoulNetworkIdentity.getPlayerUuid(player))) {
                return player;
            }
        }

        return null;
    }

    public static void causeNauseaToPlayer(UUID ownerUuid) {
        EntityPlayer player = getPlayerForUuid(ownerUuid);

        if (player != null) {
            player.addPotionEffect(new PotionEffect(Potion.confusion.id, 80));
        }
    }

    public static void causeNauseaToPlayer(ItemStack stack) {
        causeNauseaToPlayer(IBindable.resolveOwnerUuid(stack));
    }

    @Deprecated
    public static void causeNauseaToPlayer(String ownerName) {
        causeNauseaToPlayer(SoulNetworkIdentity.resolveNetworkKey(ownerName));
    }

    @Deprecated
    public static String getOwnerName(ItemStack item) {
        return IBindable.getOwnerName(item);
    }
}
