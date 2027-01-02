package WayofTime.alchemicalWizardry.common.items;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;

import WayofTime.alchemicalWizardry.AlchemicalWizardry;
import WayofTime.alchemicalWizardry.api.items.interfaces.IBindable;
import WayofTime.alchemicalWizardry.api.soulNetwork.SoulNetworkHandler;
import WayofTime.alchemicalWizardry.api.soulNetwork.SoulNetworkIdentity;
import WayofTime.alchemicalWizardry.common.spell.complex.effect.SpellHelper;

public class EnergyItems extends Item implements IBindable {

    private int energyUsed;

    public EnergyItems() {
        super();
        setCreativeTab(AlchemicalWizardry.tabBloodMagic);
    }

    public void setEnergyUsed(int par1int) {
        this.energyUsed = par1int;
    }

    public int getEnergyUsed() {
        return this.energyUsed;
    }

    @Override
    public int drainCost() {
        return this.energyUsed;
    }

    protected void damagePlayer(World world, EntityPlayer player, int damage) {
        if (world != null) {
            double posX = player.posX;
            double posY = player.posY;
            double posZ = player.posZ;
            world.playSoundEffect(
                    (float) posX + 0.5F,
                    (float) posY + 0.5F,
                    (float) posZ + 0.5F,
                    "random.fizz",
                    0.5F,
                    2.6F + (world.rand.nextFloat() - world.rand.nextFloat()) * 0.8F);
            float f = 1.0F;
            float f1 = f * 0.6F + 0.4F;
            float f2 = f * f * 0.7F - 0.5F;
            float f3 = f * f * 0.6F - 0.7F;
            for (int l = 0; l < 8; ++l) {
                world.spawnParticle(
                        "reddust",
                        posX + Math.random() - Math.random(),
                        posY + Math.random() - Math.random(),
                        posZ + Math.random() - Math.random(),
                        f1,
                        f2,
                        f3);
            }
        }
        for (int i = 0; i < damage; i++) {
            player.setHealth((player.getHealth() - 1));

            if (player.getHealth() <= 0.0005) {
                player.inventory.dropAllItems();
                break;
            }
        }
    }

    public static boolean syphonBatteries(ItemStack ist, EntityPlayer player, int damageToBeDone) {
        if (!player.worldObj.isRemote) {
            return SoulNetworkHandler.syphonAndDamageFromNetwork(ist, player, damageToBeDone);
        }
        World world = player.worldObj;
        double posX = player.posX;
        double posY = player.posY;
        double posZ = player.posZ;

        SpellHelper.sendIndexedParticleToAllAround(
                world,
                posX,
                posY,
                posZ,
                20,
                world.provider.dimensionId,
                4,
                posX,
                posY,
                posZ);
        world.playSoundEffect(
                ((float) player.posX + 0.5F),
                ((float) player.posY + 0.5F),
                ((float) player.posZ + 0.5F),
                "random.fizz",
                0.5F,
                2.6F + (world.rand.nextFloat() - world.rand.nextFloat()) * 0.8F);
        return true;
    }

    @Deprecated
    public static boolean syphonWhileInContainer(ItemStack ist, int damageToBeDone) {
        UUID ownerUuid = IBindable.resolveOwnerUuid(ist);

        if (damageToBeDone < 0 || !SoulNetworkHandler.isNetworkReady(ownerUuid)) {
            return false;
        }

        return SoulNetworkHandler.syphonFromNetwork(ownerUuid, damageToBeDone) == damageToBeDone;
    }

    public static boolean canSyphonInContainer(ItemStack ist, int damageToBeDone) {
        return ist.getItem() instanceof IBindable && SoulNetworkHandler.canSyphonFromOnlyNetwork(ist, damageToBeDone);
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

    public static boolean syphonAndDamageWhileInContainer(ItemStack ist, EntityPlayer player, int damageToBeDone) {
        if (player.worldObj.isRemote) {
            return true;
        }
        if (damageToBeDone < 0 || !SoulNetworkHandler.isNetworkReady(IBindable.resolveOwnerUuid(ist))) {
            return false;
        }
        if (!syphonWhileInContainer(ist, damageToBeDone)) {
            hurtPlayer(player, damageToBeDone);
        }

        return true;
    }

    // Used by some addon mods like Blood Arsenal
    @Deprecated
    public static boolean checkAndSetItemOwner(ItemStack item, EntityPlayer player) {
        return IBindable.checkAndSetItemOwner(item, player);
    }

    // Used by some addon mods like Blood Arsenal
    @Deprecated
    public static void setItemOwner(ItemStack item, String ownerName) {
        IBindable.setItemOwner(item, ownerName);
    }

    // Used by some addon mods like Blood Arsenal
    @Deprecated
    public static void checkAndSetItemOwner(ItemStack item, String ownerName) {
        IBindable.checkAndSetItemOwner(item, ownerName);
    }

    // Used by some addon mods like Blood Arsenal
    @Deprecated
    public static String getOwnerName(ItemStack item) {
        return IBindable.getOwnerName(item);
    }

    @Deprecated
    public static void drainPlayerNetwork(EntityPlayer player, int damageToBeDone) {
        UUID ownerUuid = SoulNetworkIdentity.getPlayerUuid(player);

        if (player.worldObj.isRemote || damageToBeDone < 0 || !SoulNetworkHandler.isNetworkReady(ownerUuid)) {
            return;
        }

        if (SoulNetworkHandler.syphonFromNetwork(ownerUuid, damageToBeDone) != damageToBeDone) {
            hurtPlayer(player, damageToBeDone);
        }
    }

    @Deprecated
    public static int getCurrentEssence(String ownerName) {
        return SoulNetworkHandler.getCurrentEssence(ownerName);
    }

    @Deprecated
    public static void setCurrentEssence(String ownerName, int amount) {
        SoulNetworkHandler.setCurrentEssence(ownerName, amount);
    }

    @Deprecated
    public static void addEssenceToMaximum(String ownerName, int amount, int maximum) {
        UUID uuid = SoulNetworkIdentity.resolveNetworkKey(ownerName);

        if (amount < 0 || maximum < 0 || !SoulNetworkHandler.isNetworkReady(uuid)) {
            return;
        }

        int current = SoulNetworkHandler.getCurrentEssence(uuid);
        if (current < maximum) {
            SoulNetworkHandler.setCurrentEssence(uuid, (int) Math.min(maximum, (long) current + amount));
        }
    }
}
