package dev.ae2security.part;

import appeng.api.config.RedstoneMode;
import appeng.api.config.Settings;
import appeng.api.parts.IPartItem;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.parts.automation.AbstractLevelEmitterPart;
import dev.ae2security.MESecurity;
import dev.ae2security.security.EmitterTrigger;
import dev.ae2security.security.SecurityAlarm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * A level-emitter-style part that emits a two-tick redstone pulse, like an observer's, when an action
 * is denied on its network. What the signal drives is up to the player. It grants and blocks nothing itself.
 */
public final class SecurityEmitterPart extends AbstractLevelEmitterPart {
    private static final String TRIGGER_TAG = "ae2security:trigger";

    private EmitterTrigger trigger = EmitterTrigger.DEFAULT;

    public SecurityEmitterPart(IPartItem<?> item) {
        super(item);
    }

    public EmitterTrigger trigger() { return trigger; }

    public void setTrigger(EmitterTrigger trigger) {
        if (trigger == null || trigger == this.trigger) return;
        this.trigger = trigger;
        getHost().markForSave();
    }

    /** Inverted: emits until an action is denied, then goes dark for the pulse. Uses AE2's emitter setting. */
    public boolean inverted() {
        return getConfigManager().getSetting(Settings.REDSTONE_EMITTER) == RedstoneMode.LOW_SIGNAL;
    }

    public void setInverted(boolean inverted) {
        getConfigManager().putSetting(Settings.REDSTONE_EMITTER, inverted ? RedstoneMode.LOW_SIGNAL : RedstoneMode.HIGH_SIGNAL);
    }

    /** Called by the alarm at the end of the server tick in which this emitter was triggered or released. */
    public void alarmChanged() {
        if (!isClientSide() && getHost() != null && getHost().isInWorld()) updateState();
    }

    @Override protected int getUpgradeSlots() { return 0; }

    /** AE2 calls this when a setting changes; there is nothing to watch, only the output to refresh. */
    @Override protected void configureWatchers() { alarmChanged(); }

    @Override protected boolean hasDirectOutput() { return true; }

    @Override protected boolean getDirectOutput() { return SecurityAlarm.pulsing(this) != inverted(); }

    @Override
    public void removeFromWorld() {
        super.removeFromWorld();
        SecurityAlarm.forget(this);
    }

    @Override
    public boolean onUseWithoutItem(Player player, Vec3 pos) {
        if (!isClientSide()) MenuOpener.open(MESecurity.EMITTER_MENU.get(), player, MenuLocators.forPart(this));
        return true;
    }

    @Override
    public void readFromNBT(ValueInput input) {
        super.readFromNBT(input);
        trigger = EmitterTrigger.byId(input.getStringOr(TRIGGER_TAG, ""));
    }

    @Override
    public void writeToNBT(ValueOutput output) {
        super.writeToNBT(output);
        if (trigger != EmitterTrigger.DEFAULT) output.putString(TRIGGER_TAG, trigger.id());
    }
}
