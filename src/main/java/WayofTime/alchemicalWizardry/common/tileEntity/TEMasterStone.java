package WayofTime.alchemicalWizardry.common.tileEntity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S35PacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.Constants;
import net.minecraftforge.common.util.ForgeDirection;

import WayofTime.alchemicalWizardry.api.Int3;
import WayofTime.alchemicalWizardry.api.alchemy.energy.Reagent;
import WayofTime.alchemicalWizardry.api.alchemy.energy.ReagentContainer;
import WayofTime.alchemicalWizardry.api.alchemy.energy.ReagentContainerInfo;
import WayofTime.alchemicalWizardry.api.alchemy.energy.ReagentRegistry;
import WayofTime.alchemicalWizardry.api.alchemy.energy.ReagentStack;
import WayofTime.alchemicalWizardry.api.event.RitualActivatedEvent;
import WayofTime.alchemicalWizardry.api.items.interfaces.IBindable;
import WayofTime.alchemicalWizardry.api.rituals.IMasterRitualStone;
import WayofTime.alchemicalWizardry.api.rituals.LocalRitualStorage;
import WayofTime.alchemicalWizardry.api.rituals.RitualBreakMethod;
import WayofTime.alchemicalWizardry.api.rituals.Rituals;
import WayofTime.alchemicalWizardry.api.soulNetwork.SoulNetworkHandler;
import WayofTime.alchemicalWizardry.api.soulNetwork.SoulNetworkIdentity;
import WayofTime.alchemicalWizardry.common.spell.complex.effect.SpellHelper;
import WayofTime.alchemicalWizardry.compat.BloodMagicWailaPlugin;
import WayofTime.alchemicalWizardry.compat.IBloodMagicWailaProvider;
import cpw.mods.fml.common.eventhandler.Event;
import mcp.mobius.waila.api.IWailaConfigHandler;
import mcp.mobius.waila.api.IWailaDataAccessor;

public class TEMasterStone extends TileEntity implements IMasterRitualStone, IBloodMagicWailaProvider {

    private String currentRitualString;
    private boolean isActive;
    private String owner;
    private String ownerUuidTag = "";
    private int cooldown;
    private int var1;
    private int direction;
    public boolean isRunning;
    public int runningTime;

    public LocalRitualStorage storage;

    private NBTTagCompound customRitualTag;

    protected ReagentContainer[] tanks;
    protected Map<Reagent, Integer> attunedTankMap;

    public TEMasterStone() {
        tanks = new ReagentContainer[] { new ReagentContainer(1000), new ReagentContainer(1000),
                new ReagentContainer(1000) };
        this.attunedTankMap = new HashMap<>();

        isActive = false;
        owner = "";
        cooldown = 0;
        var1 = 0;
        direction = 0;
        currentRitualString = "";
        isRunning = false;
        runningTime = 0;

        this.customRitualTag = new NBTTagCompound();
    }

    public void readClientNBT(NBTTagCompound tag) {
        currentRitualString = tag.getString("currentRitualString");
        isRunning = tag.getBoolean("isRunning");
        runningTime = tag.getInteger("runningTime");

        NBTTagList tagList = tag.getTagList("reagentTanks", Constants.NBT.TAG_COMPOUND);

        int size = tagList.tagCount();
        this.tanks = new ReagentContainer[size];

        for (int i = 0; i < size; i++) {
            NBTTagCompound savedTag = tagList.getCompoundTagAt(i);
            this.tanks[i] = ReagentContainer.readFromNBT(savedTag);
        }
    }

    public void writeClientNBT(NBTTagCompound tag) {
        tag.setString("currentRitualString", currentRitualString);
        tag.setBoolean("isRunning", isRunning);
        tag.setInteger("runningTime", runningTime);

        NBTTagList tagList = new NBTTagList();

        for (ReagentContainer tank : this.tanks) {
            NBTTagCompound savedTag = new NBTTagCompound();
            if (tank != null) {
                tank.writeToNBT(savedTag);
            }
            tagList.appendTag(savedTag);
        }

        tag.setTag("reagentTanks", tagList);
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        isActive = tag.getBoolean("isActive");
        owner = tag.getString("owner");
        ownerUuidTag = tag.hasKey("ownerUUID") ? tag.getString("ownerUUID") : "";

        if (tag.hasKey("ownerUUID") && ownerUuidTag.isEmpty()) {
            ownerUuidTag = "invalid";
        }
        cooldown = tag.getInteger("cooldown");
        var1 = tag.getInteger("var1");
        direction = tag.getInteger("direction");
        currentRitualString = tag.getString("currentRitualString");
        isRunning = tag.getBoolean("isRunning");
        runningTime = tag.getInteger("runningTime");

        NBTTagList tagList = tag.getTagList("reagentTanks", Constants.NBT.TAG_COMPOUND);

        int size = tagList.tagCount();
        this.tanks = new ReagentContainer[size];

        for (int i = 0; i < size; i++) {
            NBTTagCompound savedTag = tagList.getCompoundTagAt(i);
            this.tanks[i] = ReagentContainer.readFromNBT(savedTag);
        }

        NBTTagList attunedTagList = tag.getTagList("attunedTankMap", Constants.NBT.TAG_COMPOUND);

        for (int i = 0; i < attunedTagList.tagCount(); i++) {
            NBTTagCompound savedTag = attunedTagList.getCompoundTagAt(i);
            Reagent reagent = ReagentRegistry.getReagentForKey(savedTag.getString("reagent"));
            this.attunedTankMap.put(reagent, savedTag.getInteger("amount"));
        }

        customRitualTag = tag.getCompoundTag("customRitualTag");

        LocalRitualStorage newStorage = Rituals.getLocalStorage(currentRitualString);

        NBTTagCompound localStorageTag = tag.getCompoundTag("localStorage");
        if (newStorage != null) {
            newStorage.readFromNBT(localStorageTag);
            storage = newStorage;
            storage.xCoord = xCoord;
            storage.yCoord = yCoord;
            storage.zCoord = zCoord;
        }
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        tag.setBoolean("isActive", isActive);
        tag.setString("owner", owner);

        if (!ownerUuidTag.isEmpty()) {
            tag.setString("ownerUUID", ownerUuidTag);
        } else {
            tag.removeTag("ownerUUID");
        }
        tag.setInteger("cooldown", cooldown);
        tag.setInteger("var1", var1);
        tag.setInteger("direction", direction);
        tag.setString("currentRitualString", currentRitualString);
        tag.setBoolean("isRunning", isRunning);
        tag.setInteger("runningTime", runningTime);

        NBTTagList tagList = new NBTTagList();

        for (ReagentContainer tank : this.tanks) {
            NBTTagCompound savedTag = new NBTTagCompound();
            if (tank != null) {
                tank.writeToNBT(savedTag);
            }
            tagList.appendTag(savedTag);
        }

        tag.setTag("reagentTanks", tagList);

        NBTTagList attunedTagList = new NBTTagList();

        for (Entry<Reagent, Integer> entry : this.attunedTankMap.entrySet()) {
            NBTTagCompound savedTag = new NBTTagCompound();
            savedTag.setString("reagent", ReagentRegistry.getKeyForReagent(entry.getKey()));
            savedTag.setInteger("amount", entry.getValue());
            attunedTagList.appendTag(savedTag);
        }

        tag.setTag("attunedTankMap", attunedTagList);

        tag.setTag("customRitualTag", customRitualTag);

        if (storage != null) {
            NBTTagCompound localStorageTag = new NBTTagCompound();

            storage.writeToNBT(localStorageTag);
            tag.setTag("localStorage", localStorageTag);
        }
    }

    @Deprecated
    public void activateRitual(World world, int crystalLevel, ItemStack activationCrystal, EntityPlayer player,
            String crystalOwner) {
        UUID uuid = SoulNetworkIdentity.resolveNetworkKey(crystalOwner);
        if (!world.isRemote && uuid != null && uuid.equals(IBindable.resolveOwnerUuid(activationCrystal))) {
            activateRitual(world, crystalLevel, activationCrystal, player);
        }
    }

    public void activateRitual(World world, int crystalLevel, ItemStack activationCrystal, EntityPlayer player) {
        if (world.isRemote) {
            return;
        }

        String testRitual = Rituals.checkValidRitual(world, xCoord, yCoord, zCoord);

        if (testRitual.isEmpty()) {
            player.addChatMessage(new ChatComponentTranslation("message.masterstone.nothinghappened"));
            return;
        }

        // TODO
        UUID crystalOwnerUuid = IBindable.migrateOwner(activationCrystal);

        if (!SoulNetworkHandler.isNetworkReady(crystalOwnerUuid)) {
            player.addChatMessage(new ChatComponentTranslation("commands.bmuuid.unresolved"));
            return;
        }

        RitualActivatedEvent event = new RitualActivatedEvent(
                this,
                crystalOwnerUuid,
                testRitual,
                player,
                activationCrystal,
                crystalLevel);
        if (MinecraftForge.EVENT_BUS.post(event) || event.getResult() == Event.Result.DENY) {
            player.addChatMessage(new ChatComponentTranslation("message.masterstone.somethingstoppedyou"));

            return;
        }

        int eventCrystalTier = event.crystalTier;
        String eventRitualKey = event.ritualKey;
        UUID eventOwnerUuid = SoulNetworkIdentity.resolveEventOwner(crystalOwnerUuid, event.ownerUuid, event.ownerKey);

        if (!SoulNetworkHandler.isNetworkReady(eventOwnerUuid)) {
            player.addChatMessage(new ChatComponentTranslation("commands.bmuuid.unresolved"));
            return;
        }

        boolean testLevel = Rituals.canCrystalActivate(eventRitualKey, eventCrystalTier);

        if (!testLevel) {
            player.addChatMessage(new ChatComponentTranslation("message.masterstone.crystalvibrates"));

            return;
        }

        int currentEssence = SoulNetworkHandler.getCurrentEssence(eventOwnerUuid);

        if (currentEssence < Rituals.getCostForActivation(testRitual)) {
            player.addChatMessage(new ChatComponentTranslation("message.masterstone.youfeelapull"));

            return;
        }

        if (!world.isRemote) {
            if (!Rituals.startRitual(this, testRitual, player)) {
                player.addChatMessage(new ChatComponentTranslation("message.masterstone.ritualresistyou"));

                return;
            } else {
                int drain = SoulNetworkHandler
                        .syphonFromNetwork(eventOwnerUuid, Rituals.getCostForActivation(testRitual));

                if (drain > 0) {
                    player.addChatMessage(new ChatComponentTranslation("message.masterstone.energyflows"));

                    for (int i = 0; i < 12; i++) {
                        SpellHelper.sendIndexedParticleToAllAround(
                                world,
                                xCoord,
                                yCoord,
                                zCoord,
                                20,
                                worldObj.provider.dimensionId,
                                1,
                                xCoord,
                                yCoord,
                                zCoord);
                    }
                } else {
                    player.addChatMessage(new ChatComponentTranslation("message.masterstone.somethingstoppedyou"));

                    return;
                }
            }
        }

        if (!this.currentRitualString.isEmpty()) {
            Rituals.onRitualBroken(this, this.currentRitualString, RitualBreakMethod.ACTIVATE);
        }
        EntityPlayer eventOwner = SoulNetworkHandler.getPlayerForUuid(eventOwnerUuid);
        String displayName = eventOwner != null ? eventOwner.getGameProfile().getName()
                : eventOwnerUuid.equals(crystalOwnerUuid) ? IBindable.getOwnerDisplayName(activationCrystal)
                        : eventOwnerUuid.toString();

        this.setOwner(eventOwnerUuid, displayName);
        cooldown = Rituals.getInitialCooldown(testRitual);
        var1 = 0;
        currentRitualString = testRitual;
        storage = Rituals.getLocalStorage(currentRitualString);
        if (storage != null) {
            storage.setLocation(new Int3(xCoord, yCoord, zCoord));
        }
        isActive = true;
        isRunning = true;
        direction = Rituals.getDirectionOfRitual(world, xCoord, yCoord, zCoord, testRitual);
        worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
    }

    @Deprecated
    public void setOwner(String owner) {
        UUID uuid = SoulNetworkIdentity.resolveNetworkKey(owner);
        if (SoulNetworkHandler.isNetworkReady(uuid)) {
            setOwner(uuid, SoulNetworkIdentity.parseNetworkUuid(owner) == null ? owner : "");
        }
    }

    public void setOwner(UUID ownerUuid, String displayName) {
        this.ownerUuidTag = java.util.Objects.requireNonNull(ownerUuid).toString();
        this.owner = displayName == null ? "" : displayName;
        markDirty();
    }

    @Override
    public UUID getOwnerUuid() {
        if (!ownerUuidTag.isEmpty()) {
            try {
                UUID uuid = UUID.fromString(ownerUuidTag);
                return uuid.toString().equals(ownerUuidTag) ? uuid : null;
            } catch (IllegalArgumentException e) {
                return null;
            }
        }

        if (worldObj == null || worldObj.isRemote || owner.isEmpty()) {
            return null;
        }

        UUID uuid = SoulNetworkIdentity.resolveLegacyOwner(owner);

        if (SoulNetworkHandler.isNetworkReady(uuid)) {
            ownerUuidTag = uuid.toString();
            markDirty();
        }

        return uuid;
    }

    public void useOnRitualBroken() {
        Rituals.onRitualBroken(this, this.currentRitualString, RitualBreakMethod.BREAK_MRS);
    }

    public void useOnRitualBrokenExplosion() {
        Rituals.onRitualBroken(this, this.currentRitualString, RitualBreakMethod.EXPLOSION);
    }

    @Override
    public void updateEntity() {
        if (isRunning && runningTime < 100) {
            runningTime++;
        } else if (!isRunning && runningTime > 0) {
            runningTime--;
        }

        if (!isActive) {
            return;
        }

        int worldTime = (int) (worldObj.getWorldTime() % 24000);

        if (worldObj.isRemote) {
            return;
        }

        if (worldTime % 100 == 0) {
            boolean testRunes = Rituals
                    .checkDirectionOfRitualValid(worldObj, xCoord, yCoord, zCoord, currentRitualString, direction);
            SpellHelper.sendIndexedParticleToAllAround(
                    worldObj,
                    xCoord,
                    yCoord,
                    zCoord,
                    20,
                    worldObj.provider.dimensionId,
                    1,
                    xCoord,
                    yCoord,
                    zCoord);

            if (!testRunes) {
                Rituals.onRitualBroken(this, currentRitualString, RitualBreakMethod.BREAK_STONE);
                isActive = false;
                currentRitualString = "";
                worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
                return;
            }
        }

        if (!SoulNetworkHandler.isNetworkReady(getOwnerUuid())) {
            if (isRunning) {
                isRunning = false;
                markDirty();
                worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
            }
            return;
        }

        if (worldObj.getBlockPowerInput(xCoord, yCoord, zCoord) > 0) {
            if (isRunning) {
                Rituals.onRitualBroken(this, this.currentRitualString, RitualBreakMethod.REDSTONE);
                isRunning = false;
                worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
            }

            return;
        } else {
            if (!isRunning) {
                isRunning = true;
                markDirty();
                worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
            }
        }

        performRitual(worldObj, xCoord, yCoord, zCoord, currentRitualString);
    }

    @Override
    public void performRitual(World world, int x, int y, int z, String currentRitualString) {
        Rituals.performEffect(this, currentRitualString);
    }

    @Override
    public String getOwner() {
        return owner;
    }

    @Override
    public void setCooldown(int newCooldown) {
        this.cooldown = newCooldown;
    }

    @Override
    public int getCooldown() {
        return this.cooldown;
    }

    @Override
    public void setVar1(int newVar1) {
        this.var1 = newVar1;
    }

    @Override
    public int getVar1() {
        return this.var1;
    }

    @Override
    public void setActive(boolean active) {
        Rituals.onRitualBroken(this, this.currentRitualString, RitualBreakMethod.DEACTIVATE);
        this.isActive = active;
        this.isRunning = active;
        worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
    }

    @Override
    public int getDirection() {
        return this.direction;
    }

    @Override
    public World getWorld() {
        return this.getWorldObj();
    }

    @Override
    public int getXCoord() {
        return xCoord;
    }

    @Override
    public int getYCoord() {
        return yCoord;
    }

    @Override
    public int getZCoord() {
        return zCoord;
    }

    public String getCurrentRitual() {
        return this.currentRitualString;
    }

    public void setCurrentRitual(String str) {
        this.currentRitualString = str;
    }

    @Override
    public Packet getDescriptionPacket() {
        NBTTagCompound nbttagcompound = new NBTTagCompound();
        writeClientNBT(nbttagcompound);
        return new S35PacketUpdateTileEntity(xCoord, yCoord, zCoord, -999, nbttagcompound);
    }

    @Override
    public void onDataPacket(NetworkManager net, S35PacketUpdateTileEntity packet) {
        super.onDataPacket(net, packet);
        readClientNBT(packet.func_148857_g());
    }

    @Override
    public AxisAlignedBB getRenderBoundingBox() {
        double renderExtention = 1.0d;
        return AxisAlignedBB.getBoundingBox(
                xCoord - renderExtention,
                yCoord - renderExtention,
                zCoord - renderExtention,
                xCoord + 1 + renderExtention,
                yCoord + 1 + renderExtention,
                zCoord + 1 + renderExtention);
    }

    /* ISegmentedReagentHandler */
    @Override
    public int fill(ForgeDirection from, ReagentStack resource, boolean doFill) {
        if (doFill) {
            worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
        }

        int totalFill = 0;

        boolean useTankLimit = !this.attunedTankMap.isEmpty();

        if (resource != null) {
            int totalTanksFillable = useTankLimit ? this.getTanksTunedToReagent(resource.reagent) : this.tanks.length;
            int tanksFilled = 0;

            int maxFill = resource.amount;

            for (int i = this.tanks.length - 1; i >= 0; i--) {
                ReagentStack remainingStack = resource.copy();
                remainingStack.amount = maxFill - totalFill;

                boolean doesReagentMatch = tanks[i].getReagent() != null
                        && tanks[i].getReagent().isReagentEqual(remainingStack);

                if (doesReagentMatch) {
                    totalFill += tanks[i].fill(remainingStack, doFill);
                    tanksFilled++;
                } else {
                    continue;
                }

                if (totalFill >= maxFill || tanksFilled >= totalTanksFillable) {
                    return totalFill;
                }
            }

            if (tanksFilled >= totalTanksFillable) {
                return totalFill;
            }

            for (int i = this.tanks.length - 1; i >= 0; i--) {
                ReagentStack remainingStack = resource.copy();
                remainingStack.amount = maxFill - totalFill;

                boolean isTankEmpty = tanks[i].getReagent() == null;

                if (isTankEmpty) {
                    totalFill += tanks[i].fill(remainingStack, doFill);
                    tanksFilled++;
                } else {
                    continue;
                }

                if (totalFill >= maxFill || tanksFilled >= totalTanksFillable) {
                    return totalFill;
                }
            }
        }
        return totalFill;
    }

    @Override
    public ReagentStack drain(ForgeDirection from, ReagentStack resource, boolean doDrain) {
        if (resource == null) {
            return null;
        }

        if (doDrain) {
            worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
        }

        int maxDrain = resource.amount;
        Reagent reagent = resource.reagent;
        int drained = 0;

        for (ReagentContainer tank : tanks) {
            if (drained >= maxDrain) {
                break;
            }

            if (resource.isReagentEqual(tank.getReagent())) {
                ReagentStack drainStack = tank.drain(maxDrain - drained, doDrain);
                if (drainStack != null) {
                    drained += drainStack.amount;
                }
            }
        }

        return new ReagentStack(reagent, drained);
    }

    /* Only returns the amount from the first available tank */
    @Override
    public ReagentStack drain(ForgeDirection from, int maxDrain, boolean doDrain) {
        for (ReagentContainer tank : tanks) {
            ReagentStack stack = tank.drain(maxDrain, doDrain);
            if (stack != null) {
                if (doDrain) {
                    worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
                }

                return stack;
            }
        }

        return null;
    }

    @Override
    public boolean canFill(ForgeDirection from, Reagent reagent) {
        return true;
    }

    @Override
    public boolean canDrain(ForgeDirection from, Reagent reagent) {
        return true;
    }

    @Override
    public ReagentContainerInfo[] getContainerInfo(ForgeDirection from) {
        ReagentContainerInfo[] info = new ReagentContainerInfo[this.getNumberOfTanks()];
        for (int i = 0; i < this.getNumberOfTanks(); i++) {
            info[i] = tanks[i].getInfo();
        }
        return info;
    }

    @Override
    public int getNumberOfTanks() {
        return tanks.length;
    }

    @Override
    public int getTanksTunedToReagent(Reagent reagent) {
        if (this.attunedTankMap.containsKey(reagent) && this.attunedTankMap.get(reagent) != null) {
            return this.attunedTankMap.get(reagent);
        }
        return 0;
    }

    @Override
    public void setTanksTunedToReagent(Reagent reagent, int total) {
        if (total == 0 && this.attunedTankMap.containsKey(reagent)) {
            this.attunedTankMap.remove(reagent);
            return;
        }

        this.attunedTankMap.put(reagent, total);
    }

    @Override
    public Map<Reagent, Integer> getAttunedTankMap() {
        return this.attunedTankMap;
    }

    @Override
    public boolean areTanksEmpty() {
        for (ReagentContainer tank : this.tanks) {
            if (tank != null && tank.getReagent() != null) {
                return false;
            }
        }

        return true;
    }

    @Override
    public NBTTagCompound getCustomRitualTag() {
        return this.customRitualTag;
    }

    @Override
    public void setCustomRitualTag(NBTTagCompound tag) {
        this.customRitualTag = tag;
    }

    @Override
    public int getRunningTime() {
        return this.runningTime;
    }

    @Override
    public LocalRitualStorage getLocalStorage() {
        return storage;
    }

    @Override
    public void setLocalStorage(LocalRitualStorage storage) {
        this.storage = storage;
    }

    @Override
    public void getWailaBody(ItemStack itemStack, List<String> currenttip, IWailaDataAccessor accessor,
            IWailaConfigHandler config) {
        if (!config.getConfig(BloodMagicWailaPlugin.WAILA_CONFIG_RITUAL)) return;

        final NBTTagCompound tag = accessor.getNBTData();
        if (tag.hasKey("owner")) {
            currenttip.add(StatCollector.translateToLocal("tooltip.waila.owner") + tag.getString("owner"));
        }

        currenttip.add(
                StatCollector.translateToLocal(
                        "tooltip.waila." + (tag.getBoolean("ownershipPaused") ? "ownershipPaused"
                                : tag.getBoolean("active") ? "active" : "notActive")));
        if (tag.hasKey("currentRitualId")) {
            currenttip.add(
                    StatCollector.translateToLocal("tooltip.waila.ritualString")
                            + Rituals.getLocalizedNameOfRitual(tag.getString("currentRitualId")));
        }

    }

    @Override
    public void getWailaNBTData(final EntityPlayerMP player, final TileEntity tile, final NBTTagCompound tag,
            final World world, int x, int y, int z) {
        if (!getOwner().isEmpty()) {
            tag.setString("owner", getOwner());
        }
        if (!getCurrentRitual().isEmpty()) {
            tag.setString("currentRitualId", getCurrentRitual());
        }
        tag.setBoolean("active", isActive);
        tag.setBoolean("ownershipPaused", isActive && !SoulNetworkHandler.isNetworkReady(getOwnerUuid()));
    }
}
