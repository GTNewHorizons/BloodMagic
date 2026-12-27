package WayofTime.alchemicalWizardry.compat;

import java.util.function.Function;

import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.entity.player.EntityPlayer;

import com.gtnewhorizons.dashboard.api.InfoTagRegistry;

import WayofTime.alchemicalWizardry.api.alchemy.energy.Reagent;
import WayofTime.alchemicalWizardry.api.spell.APISpellHelper;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Info Text tags for Dashboard. Only called when Dashboard is loaded. */
@SideOnly(Side.CLIENT)
public final class DashboardTags {

    /** The server sends the LP and incense once a second. */
    private static final int REFRESH_TICKS = 20;
    /** The reagent and extra health of Omega armor can change every tick. */
    private static final int ARMOR_REFRESH_TICKS = 5;

    private DashboardTags() {}

    public static void register() {
        register("lp", REFRESH_TICKS, APISpellHelper::getPlayerLPTag);
        register("max_lp", REFRESH_TICKS, APISpellHelper::getPlayerMaxLPTag);
        register("incense", REFRESH_TICKS, APISpellHelper::getCurrentIncense);
        register("reagent", ARMOR_REFRESH_TICKS, DashboardTags::getReagentName);
        register("reagent_amount", ARMOR_REFRESH_TICKS, APISpellHelper::getPlayerCurrentReagentAmount);
        register("max_reagent_amount", ARMOR_REFRESH_TICKS, APISpellHelper::getPlayerMaxReagentAmount);
        register("extra_health", ARMOR_REFRESH_TICKS, APISpellHelper::getCurrentAdditionalHP);
        register("max_extra_health", ARMOR_REFRESH_TICKS, APISpellHelper::getCurrentAdditionalMaxHP);
    }

    private static void register(String name, int refreshTicks, Function<EntityClientPlayerMP, Object> value) {
        InfoTagRegistry.registerPlayer("bloodmagic:" + name, "bloodmagic", refreshTicks, value);
    }

    /** Empty when none is left, since the last type stays saved after it runs out. */
    private static String getReagentName(EntityPlayer player) {
        Reagent reagent = APISpellHelper.getPlayerReagentType(player);
        return reagent != null && APISpellHelper.getPlayerCurrentReagentAmount(player) > 0 ? reagent.name() : "";
    }
}
