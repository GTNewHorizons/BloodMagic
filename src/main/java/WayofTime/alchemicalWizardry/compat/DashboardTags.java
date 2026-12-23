package WayofTime.alchemicalWizardry.compat;

import com.gtnewhorizons.dashboard.api.InfoTagRegistry;

import WayofTime.alchemicalWizardry.api.spell.APISpellHelper;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Info Text tags for Dashboard. Only called when Dashboard is loaded. */
@SideOnly(Side.CLIENT)
public final class DashboardTags {

    private static final String GROUP = "bloodmagic";
    /** The server sends the LP once a second. */
    private static final int REFRESH_TICKS = 20;

    private DashboardTags() {}

    public static void register() {
        InfoTagRegistry.registerPlayer("bloodmagic:lp", GROUP, REFRESH_TICKS, APISpellHelper::getPlayerLPTag);
        InfoTagRegistry.registerPlayer("bloodmagic:max_lp", GROUP, REFRESH_TICKS, APISpellHelper::getPlayerMaxLPTag);
    }
}
