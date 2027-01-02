package WayofTime.alchemicalWizardry.api.event;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

import WayofTime.alchemicalWizardry.api.rituals.IMasterRitualStone;
import cpw.mods.fml.common.eventhandler.Cancelable;

@Cancelable
public class RitualActivatedEvent extends RitualEvent {

    public final EntityPlayer player;
    public final ItemStack crystalStack;
    public int crystalTier;

    public RitualActivatedEvent(IMasterRitualStone mrs, String ownerKey, String ritualKey, EntityPlayer player,
            ItemStack activationCrystal, int crystalTier) {
        super(mrs, ownerKey, ritualKey);

        this.player = player;
        this.crystalStack = activationCrystal;
        this.crystalTier = crystalTier;
    }

    public RitualActivatedEvent(IMasterRitualStone mrs, UUID ownerUuid, String ritualKey, EntityPlayer player,
            ItemStack activationCrystal, int crystalTier) {
        super(mrs, ownerUuid, ritualKey);

        this.player = player;
        this.crystalStack = activationCrystal;
        this.crystalTier = crystalTier;
    }
}
