package WayofTime.alchemicalWizardry.api.event;

import java.util.UUID;

import WayofTime.alchemicalWizardry.api.rituals.IMasterRitualStone;
import WayofTime.alchemicalWizardry.api.soulNetwork.SoulNetworkIdentity;
import cpw.mods.fml.common.eventhandler.Event;

public class RitualEvent extends Event {

    public final IMasterRitualStone mrs;
    public String ownerKey;
    public UUID ownerUuid;

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public final String ritualKey;

    public RitualEvent(IMasterRitualStone mrs, String ownerKey, String ritualKey) {
        this.mrs = mrs;
        this.ownerKey = ownerKey;
        this.ownerUuid = SoulNetworkIdentity.resolveNetworkKey(ownerKey);
        this.ritualKey = ritualKey;
    }

    public RitualEvent(IMasterRitualStone mrs, UUID ownerUuid, String ritualKey) {
        this.mrs = mrs;
        this.ownerUuid = java.util.Objects.requireNonNull(ownerUuid);
        this.ownerKey = ownerUuid.toString();
        this.ritualKey = ritualKey;
    }
}
