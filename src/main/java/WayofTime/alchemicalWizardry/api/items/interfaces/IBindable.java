package WayofTime.alchemicalWizardry.api.items.interfaces;

import java.util.List;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import WayofTime.alchemicalWizardry.AlchemicalWizardry;
import WayofTime.alchemicalWizardry.api.soulNetwork.SoulNetworkHandler;
import WayofTime.alchemicalWizardry.api.soulNetwork.SoulNetworkIdentity;
import WayofTime.alchemicalWizardry.common.items.EnergyItems;
import WayofTime.alchemicalWizardry.common.spell.complex.effect.SpellHelper;

public interface IBindable {

    /**
     * Used by bound tools and the energy blaster/bazooka to check if they should skip their right click function.
     * Drains the soul network by the amount returned by rightClickCost.
     */
    default boolean checkRightClick(ItemStack item, World world, EntityPlayer player) {
        if (toggle(item, world, player)) {
            return true;
        }

        if (world.isRemote) {
            return true;
        }

        if (!isActive(item) || SpellHelper.isFakePlayer(world, player)) {
            return true;
        }

        if (isBoundTool() && AlchemicalWizardry.disableBoundToolsRightClick) {
            return true;
        }

        if (player.isPotionActive(AlchemicalWizardry.customPotionInhibit)) {
            return true;
        }

        if (!(player.capabilities.isCreativeMode || EnergyItems.syphonBatteries(item, player, rightClickCost()))) {
            return true;
        }

        return false;
    }

    /**
     * Adds the active state and owner information to an item if it has the relevant tags.
     */
    default void addBindingInformation(ItemStack item, List<String> tooltip) {
        NBTTagCompound itemTag = getTag(item);
        if (itemTag.getBoolean("isActive")) {
            tooltip.add(StatCollector.translateToLocal("tooltip.sigil.state.activated"));
        } else if (itemTag.hasKey("isActive")) { // Only if present and set to false rather than not present at all
            tooltip.add(StatCollector.translateToLocal("tooltip.sigil.state.deactivated"));
        }

        String owner = getOwnerDisplayName(item);

        if (!owner.isEmpty()) {
            tooltip.add(StatCollector.translateToLocal("tooltip.owner.currentowner") + " " + owner);
        }
    }

    static void setActive(ItemStack item, boolean state) {
        NBTTagCompound itemTag = getTag(item);
        itemTag.setBoolean("isActive", state);
        if (!state) {
            itemTag.removeTag("ownerPaused");
        }
    }

    static boolean isActive(ItemStack item) {
        NBTTagCompound itemTag = getTag(item);
        if (!itemTag.getBoolean("isActive")) {
            return false;
        }
        if (!SoulNetworkHandler.isServerThread()) {
            return !itemTag.getBoolean("ownerPaused");
        }
        boolean ready = isOwnerReady(item);
        if (ready) {
            itemTag.removeTag("ownerPaused");
        } else {
            itemTag.setBoolean("ownerPaused", true);
        }
        return ready;
    }

    static boolean isOwnerReady(ItemStack item) {
        return item != null && SoulNetworkHandler.isNetworkReady(resolveOwnerUuid(item));
    }

    static NBTTagCompound getTag(ItemStack item) {
        NBTTagCompound itemTag = item.getTagCompound();

        if (itemTag == null) {
            item.setTagCompound(new NBTTagCompound());
            itemTag = item.getTagCompound();
        }
        return itemTag;
    }

    default boolean toggle(ItemStack item, World world, EntityPlayer player) {
        if (!checkAndSetItemOwner(item, player)) {
            return true;
        }
        if (player.isSneaking()) {
            setActive(item, !isActive(item));
            setDrainTick(item, world);
            return true;
        }
        return false;
    }

    /**
     * Checks if the current tick is the proper tick to do a passive drain based on getDrainTicks. If it is, it runs
     * doPassiveDrain and returns true. Otherwise, returns false.
     */
    default boolean checkPassiveDrain(ItemStack item, World world, EntityPlayer player) {
        NBTTagCompound itemTag = getTag(item);
        if (world.getTotalWorldTime() % this.drainTicks() == itemTag.getInteger("worldTimeDelay") && isActive(item)) {
            this.doPassiveDrain(item, player);
            return true;
        }
        return false;
    }

    /**
     * The action to take when checkPassiveDrain is run on the proper tick based on getDrainTicks.
     */
    default void doPassiveDrain(ItemStack item, EntityPlayer player) {
        if (!player.worldObj.isRemote && !isOwnerReady(item)) {
            return;
        }
        if (!player.capabilities.isCreativeMode) {
            if (!EnergyItems.syphonBatteries(item, player, drainCost())) {
                setActive(item, false);
            }
        }
    }

    /**
     * Sets the drain tick delay based on the current world age and getDrainTicks().
     */
    default void setDrainTick(ItemStack item, World world) {
        getTag(item).setInteger("worldTimeDelay", (int) (world.getTotalWorldTime() - 1) % this.drainTicks());
    }

    static boolean checkAndSetItemOwner(ItemStack item, EntityPlayer player) {
        return !SpellHelper.isFakePlayer(player) && SoulNetworkHandler.checkAndSetItemPlayer(item, player);
    }

    /**
     * Sets the item's owner even if it already has one.
     */
    @Deprecated
    static void setItemOwner(ItemStack item, String ownerName) {
        UUID uuid = SoulNetworkIdentity.resolveNetworkKey(ownerName);
        if (SoulNetworkHandler.isNetworkReady(uuid)) {
            if (SoulNetworkIdentity.parseNetworkUuid(ownerName) != null) {
                setItemOwner(item, uuid);
            } else {
                setItemOwner(item, uuid, ownerName);
            }
        }
    }

    /**
     * Sets the item's owner only if it does not already have one.
     */
    @Deprecated
    static void checkAndSetItemOwner(ItemStack item, String ownerName) {
        if (!hasOwner(item)) {
            setItemOwner(item, ownerName);
        }
    }

    static void setItemOwner(ItemStack item, UUID ownerUuid) {
        java.util.Objects.requireNonNull(ownerUuid);

        NBTTagCompound tag = getTag(item);
        tag.setString("ownerUUID", ownerUuid.toString());
        tag.removeTag("ownerDisplayName");
        tag.removeTag("ownerName");
    }

    static void setItemOwner(ItemStack item, UUID ownerUuid, String displayName) {
        setItemOwner(item, ownerUuid);

        if (displayName != null && !displayName.isEmpty()) {
            getTag(item).setString("ownerDisplayName", displayName);
        }
    }

    static void checkAndSetItemOwner(ItemStack item, UUID ownerUuid) {
        if (!hasOwner(item)) {
            setItemOwner(item, ownerUuid);
        }
    }

    static void copyOwner(ItemStack source, ItemStack destination) {
        if (hasOwner(destination) || !hasOwner(source)) {
            return;
        }
        NBTTagCompound sourceTag = source.getTagCompound();
        NBTTagCompound destinationTag = getTag(destination);
        for (String key : new String[] { "ownerUUID", "ownerName", "ownerDisplayName" }) {
            if (sourceTag.hasKey(key)) {
                destinationTag.setTag(key, sourceTag.getTag(key).copy());
            }
        }
    }

    static String getOwnerDisplayName(ItemStack item) {
        NBTTagCompound tag = item.getTagCompound();

        if (tag == null) {
            return "";
        }

        if (tag.hasKey("ownerUUID")) {
            UUID ownerUuid = getOwnerUuid(item);

            if (ownerUuid == null) {
                return "";
            }

            String displayName = tag.getString("ownerDisplayName");
            return displayName.isEmpty() ? ownerUuid.toString() : displayName;
        }

        return tag.getString("ownerName");
    }

    static UUID getOwnerUuid(ItemStack item) {
        NBTTagCompound tag = item.getTagCompound();

        if (tag == null || !tag.hasKey("ownerUUID", 8)) {
            return null;
        }

        try {
            String value = tag.getString("ownerUUID");
            UUID uuid = UUID.fromString(value);
            return uuid.toString().equals(value) ? uuid : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static UUID resolveOwnerUuid(ItemStack item) {
        NBTTagCompound tag = item.getTagCompound();

        if (tag == null) {
            return null;
        }

        if (tag.hasKey("ownerUUID")) {
            return getOwnerUuid(item);
        }

        return SoulNetworkIdentity.resolveLegacyOwner(tag.getString("ownerName"));
    }

    static UUID migrateOwner(ItemStack item) {
        NBTTagCompound tag = item.getTagCompound();

        if (tag == null) {
            return null;
        }

        if (tag.hasKey("ownerUUID")) {
            return getOwnerUuid(item);
        }

        String legacyName = tag.getString("ownerName");
        UUID ownerUuid = resolveOwnerUuid(item);

        if (SoulNetworkHandler.isNetworkReady(ownerUuid)) {
            setItemOwner(item, ownerUuid, legacyName);
        }

        return ownerUuid;
    }

    static boolean hasOwner(ItemStack item) {
        NBTTagCompound tag = item.getTagCompound();

        return tag != null && (tag.hasKey("ownerUUID")
                || (tag.hasKey("ownerName") && (!tag.hasKey("ownerName", 8) || !tag.getString("ownerName").isEmpty())));
    }

    static void clearOwner(ItemStack item) {
        NBTTagCompound tag = item.getTagCompound();

        if (tag != null) {
            tag.removeTag("ownerUUID");
            tag.removeTag("ownerDisplayName");
            tag.removeTag("ownerName");
        }
    }

    @Deprecated
    static String getOwnerName(ItemStack item) {
        NBTTagCompound tag = item.getTagCompound();
        if (tag == null) {
            return "";
        }
        if (tag.hasKey("ownerUUID")) {
            UUID uuid = getOwnerUuid(item);
            return uuid == null ? "" : uuid.toString();
        }
        return tag.getString("ownerName");
    }

    /**
     * The number of ticks between passive drains from the soul network while the item is active.
     */
    default int drainTicks() {
        return 200;
    }

    /**
     * Return true if the right click function should be disabled with the config disableBoundToolsRightClick.
     */
    default boolean isBoundTool() {
        return false;
    }

    /**
     * The cost to use the right click function of this item. Used by bound tools and the Energy Blaster/Bazooka.
     */
    default int rightClickCost() {
        return 0;
    }

    /**
     * The amount of LP drained from the soul network for each passive drain while the item is active.
     */
    default int drainCost() {
        return 0;
    }
}
