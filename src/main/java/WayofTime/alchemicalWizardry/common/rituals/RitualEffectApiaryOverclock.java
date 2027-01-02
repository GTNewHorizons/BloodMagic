package WayofTime.alchemicalWizardry.common.rituals;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;

import WayofTime.alchemicalWizardry.api.rituals.IMasterRitualStone;
import WayofTime.alchemicalWizardry.api.rituals.RitualComponent;
import WayofTime.alchemicalWizardry.api.rituals.RitualEffect;
import WayofTime.alchemicalWizardry.api.soulNetwork.LifeEssenceNetwork;
import WayofTime.alchemicalWizardry.api.soulNetwork.SoulNetworkHandler;

public class RitualEffectApiaryOverclock extends RitualEffect {

    @Override
    public void performEffect(IMasterRitualStone ritualStone) {
        UUID owner = ritualStone.getOwnerUuid();
        if (!SoulNetworkHandler.isNetworkReady(owner)) {
            return;
        }
        World worldSave = MinecraftServer.getServer().worldServers[0];
        LifeEssenceNetwork data = SoulNetworkHandler.getNetwork(worldSave, owner);

        int currentEssence = data.getCurrentEssence();
        World world = ritualStone.getWorld();
        int x = ritualStone.getXCoord();
        int y = ritualStone.getYCoord();
        int z = ritualStone.getZCoord();

        if (currentEssence < this.getCostPerRefresh()) {
            EntityPlayer entityOwner = SoulNetworkHandler.getPlayerForUuid(owner);

            if (entityOwner == null) {
                return;
            }

            entityOwner.addPotionEffect(new PotionEffect(Potion.confusion.id, 80));
        }
    }

    @Override
    public int getCostPerRefresh() {
        return 10;
    }

    @Override
    public List<RitualComponent> getRitualComponentList() {
        ArrayList<RitualComponent> apiaryRitual = new ArrayList<>();
        apiaryRitual.add(new RitualComponent(1, 0, 0, RitualComponent.DUSK));
        apiaryRitual.add(new RitualComponent(1, 0, 1, RitualComponent.DUSK));
        apiaryRitual.add(new RitualComponent(1, 0, -1, RitualComponent.DUSK));
        apiaryRitual.add(new RitualComponent(-1, 0, -1, RitualComponent.DUSK));
        apiaryRitual.add(new RitualComponent(-1, 0, 1, RitualComponent.DUSK));
        apiaryRitual.add(new RitualComponent(-1, 0, 0, RitualComponent.DUSK));
        apiaryRitual.add(new RitualComponent(0, 0, -1, RitualComponent.DUSK));
        apiaryRitual.add(new RitualComponent(0, 0, 1, RitualComponent.DUSK));
        return apiaryRitual;
    }
}
