package WayofTime.alchemicalWizardry.api.soulNetwork;

import net.minecraft.nbt.NBTTagCompound;

public class LifeEssenceNetwork extends net.minecraft.world.WorldSavedData {

    private int currentEssence;
    private int maxEssence;
    private int maxOrb;
    private String migratedFrom = "";
    private String networkOwnerUuid = "";
    private LifeEssenceNetwork migrationTarget;
    private NBTTagCompound reconciledLegacy = new NBTTagCompound();
    private boolean reconciliationLocked;

    public LifeEssenceNetwork(String par1Str) {
        super(par1Str);
        currentEssence = 0;
        // can be lower than currentEssence (overfilled) with runes of the orb
        maxEssence = 1;
        maxOrb = 0;
    }

    @Override
    public void markDirty() {
        setDirty(true);
    }

    @Override
    public void setDirty(boolean dirty) {
        if (migrationTarget != null) {
            if (dirty) {
                migrationTarget.markDirty();
            }

            super.setDirty(false);
            return;
        }

        super.setDirty(dirty);
    }

    void retireTo(LifeEssenceNetwork target) {
        if (target == null || target == this || target.migrationTarget != null) {
            throw new IllegalArgumentException("Invalid soul network migration target");
        }

        if (migrationTarget != null && migrationTarget != target) {
            throw new IllegalStateException("Soul network already retired");
        }

        migrationTarget = target;
        setDirty(false);
    }

    public int getCurrentEssence() {
        return migrationTarget == null ? currentEssence : migrationTarget.getCurrentEssence();
    }

    public void setCurrentEssence(int currentEssence) {
        if (migrationTarget != null) {
            migrationTarget.setCurrentEssence(currentEssence);
            return;
        }

        requireUnlocked();
        this.currentEssence = currentEssence;
        markDirty();
    }

    public int getMaxEssence() {
        return migrationTarget == null ? maxEssence : migrationTarget.getMaxEssence();
    }

    public void setMaxEssence(int maxEssence) {
        if (migrationTarget != null) {
            migrationTarget.setMaxEssence(maxEssence);
            return;
        }

        requireUnlocked();
        this.maxEssence = maxEssence;
        markDirty();
    }

    public int getMaxOrb() {
        return migrationTarget == null ? maxOrb : migrationTarget.getMaxOrb();
    }

    public void setMaxOrb(int maxOrb) {
        if (migrationTarget != null) {
            migrationTarget.setMaxOrb(maxOrb);
            return;
        }

        requireUnlocked();
        this.maxOrb = maxOrb;
        markDirty();
    }

    void setReconciliationLocked(boolean locked) {
        reconciliationLocked = locked;
    }

    boolean isReconciliationLocked() {
        return reconciliationLocked;
    }

    private void requireUnlocked() {
        if (reconciliationLocked) {
            throw new IllegalStateException("Soul network reconciliation pending");
        }
    }

    java.util.Set<String> getReconciliationKeys() {
        return reconciledLegacy.func_150296_c();
    }

    String getReconciliation(String name) {
        return reconciledLegacy.getString(name);
    }

    void recordReconciliation(String name, String receipt) {
        requireUnlocked();
        reconciledLegacy.setString(name, receipt);
        markDirty();
    }

    public LifeEssenceNetwork copyTo(String saveName) {
        LifeEssenceNetwork copy = new LifeEssenceNetwork(saveName);
        NBTTagCompound tag = new NBTTagCompound();

        writeToNBT(tag);
        copy.readFromNBT(tag);

        return copy;
    }

    String getNetworkOwnerUuid() {
        return networkOwnerUuid;
    }

    void setNetworkOwnerUuid(java.util.UUID uuid) {
        if (!networkOwnerUuid.isEmpty() && !uuid.toString().equals(networkOwnerUuid)) {
            throw new IllegalStateException("Conflicting soul network UUID: " + uuid);
        }
        networkOwnerUuid = uuid.toString();
    }

    public String getMigratedFrom() {
        return migratedFrom;
    }

    void setMigratedFrom(String legacyName) {
        migratedFrom = legacyName;
        markDirty();
    }

    @Override
    public void readFromNBT(NBTTagCompound nbttagcompound) {
        currentEssence = nbttagcompound.getInteger("currentEssence");
        maxEssence = nbttagcompound.getInteger("maxEssence");
        maxOrb = nbttagcompound.getInteger("maxOrb");
        migratedFrom = nbttagcompound.getString("migratedFrom");
        networkOwnerUuid = nbttagcompound.hasKey("networkOwnerUuid") ? nbttagcompound.getString("networkOwnerUuid")
                : "";
        if (nbttagcompound.hasKey("networkOwnerUuid") && networkOwnerUuid.isEmpty()) {
            networkOwnerUuid = "invalid";
        }
        reconciledLegacy = (NBTTagCompound) nbttagcompound.getCompoundTag("reconciledLegacy").copy();
    }

    @Override
    public void writeToNBT(NBTTagCompound nbttagcompound) {
        nbttagcompound.setTag("reconciledLegacy", reconciledLegacy.copy());
        if (!networkOwnerUuid.isEmpty()) {
            nbttagcompound.setString("networkOwnerUuid", networkOwnerUuid);
        }
        nbttagcompound.setInteger("currentEssence", currentEssence);
        nbttagcompound.setInteger("maxEssence", maxEssence);
        nbttagcompound.setInteger("maxOrb", maxOrb);
        if (!migratedFrom.isEmpty()) {
            nbttagcompound.setString("migratedFrom", migratedFrom);
        }
    }
}
