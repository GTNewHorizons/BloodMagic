package WayofTime.alchemicalWizardry.api.event;

import java.util.UUID;

import WayofTime.alchemicalWizardry.api.soulNetwork.SoulNetworkIdentity;
import cpw.mods.fml.common.eventhandler.Event;

public class SoulNetworkEvent extends Event {

    public String ownerNetwork;
    public UUID ownerUuid;

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public int drainAmount;

    public SoulNetworkEvent(String ownerNetwork, int drainAmount) {
        super();
        this.ownerNetwork = ownerNetwork;
        this.ownerUuid = SoulNetworkIdentity.resolveNetworkKey(ownerNetwork);
        this.drainAmount = drainAmount;
    }

    public SoulNetworkEvent(UUID ownerUuid, int drainAmount) {
        super();
        this.ownerUuid = java.util.Objects.requireNonNull(ownerUuid);
        this.ownerNetwork = ownerUuid.toString();
        this.drainAmount = drainAmount;
    }

    public String getOwnerNetwork() {
        return this.ownerNetwork;
    }

    public int getDrainAmount() {
        return this.drainAmount;
    }
}
