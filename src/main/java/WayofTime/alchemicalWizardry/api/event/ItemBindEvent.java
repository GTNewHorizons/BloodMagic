package WayofTime.alchemicalWizardry.api.event;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

import WayofTime.alchemicalWizardry.api.soulNetwork.SoulNetworkIdentity;
import cpw.mods.fml.common.eventhandler.Cancelable;
import cpw.mods.fml.common.eventhandler.Event;

@Cancelable
public class ItemBindEvent extends Event {

    public final EntityPlayer player;
    public String key;
    public UUID ownerUuid;

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public ItemStack itemStack;

    public ItemBindEvent(EntityPlayer player, String key, ItemStack itemStack) {
        super();
        this.player = player;
        this.key = key;
        this.ownerUuid = SoulNetworkIdentity.resolveNetworkKey(key);
        this.itemStack = itemStack;
    }

    public ItemBindEvent(EntityPlayer player, UUID ownerUuid, ItemStack itemStack) {
        super();
        this.player = player;
        this.ownerUuid = java.util.Objects.requireNonNull(ownerUuid);
        this.key = ownerUuid.toString();
        this.itemStack = itemStack;
    }
}
