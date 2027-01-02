package WayofTime.alchemicalWizardry.api.rituals;

import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

import WayofTime.alchemicalWizardry.api.alchemy.energy.ISegmentedReagentHandler;

public interface IMasterRitualStone extends ISegmentedReagentHandler {

    void performRitual(World world, int x, int y, int z, String ritualID);

    String getOwner();

    default UUID getOwnerUuid() {
        return null;
    }

    void setCooldown(int newCooldown);

    int getCooldown();

    void setVar1(int newVar1);

    int getVar1();

    void setActive(boolean active);

    int getDirection();

    World getWorld();

    int getXCoord();

    int getYCoord();

    int getZCoord();

    NBTTagCompound getCustomRitualTag();

    void setCustomRitualTag(NBTTagCompound tag);

    boolean areTanksEmpty();

    int getRunningTime();

    LocalRitualStorage getLocalStorage();

    void setLocalStorage(LocalRitualStorage storage);
}
