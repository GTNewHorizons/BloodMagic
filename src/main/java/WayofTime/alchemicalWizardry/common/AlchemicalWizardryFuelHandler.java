package WayofTime.alchemicalWizardry.common;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.server.MinecraftServer;

import WayofTime.alchemicalWizardry.ModItems;
import WayofTime.alchemicalWizardry.api.items.interfaces.IBindable;
import WayofTime.alchemicalWizardry.api.soulNetwork.SoulNetworkHandler;
import WayofTime.alchemicalWizardry.common.items.LavaCrystal;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.IFuelHandler;

public class AlchemicalWizardryFuelHandler implements IFuelHandler {

    @Override
    public int getBurnTime(ItemStack fuel) {
        if (fuel == null) {
            return 0;
        }

        Item fuelItem = fuel.getItem();

        if (fuelItem.equals(ModItems.lavaCrystal)) {
            LavaCrystal item = (LavaCrystal) fuel.getItem();

            if (item.hasEnoughEssence(fuel)) {
                return 200;
            } else {
                NBTTagCompound tag = fuel.getTagCompound();

                if (tag == null) {
                    return 0;
                }

                MinecraftServer mcServer = FMLCommonHandler.instance().getMinecraftServerInstance();
                if (mcServer == null) {
                    return 0;
                }

                if (mcServer.getConfigurationManager() == null) {
                    return 0;
                }

                EntityPlayer owner = SoulNetworkHandler.getPlayerForUuid(IBindable.resolveOwnerUuid(fuel));

                if (owner == null) {
                    return 0;
                }

                owner.addPotionEffect(new PotionEffect(Potion.confusion.id, 80));
                return 0;
            }
        }

        return 0;
    }
}
