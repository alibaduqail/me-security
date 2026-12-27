package dev.ae2security.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.ToIntFunction;

import dev.ae2security.network.DenialLog;
import dev.ae2security.network.PolicyEditResult;
import dev.ae2security.network.PolicySnapshot;
import dev.ae2security.security.Permission;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;

final class SecurityScreenText {
    private SecurityScreenText() {
    }

    static Component playerTooltip(PolicySnapshot.PlayerEntry player) {
        return Component.translatable(player.online() ? "screen.ae2security.player_online"
                : "screen.ae2security.player_offline", player.name()).append("\n").append(player.trusted()
                        ? Component.translatable("screen.ae2security.player_access", names(player.permissions(), true))
                        : Component.translatable("screen.ae2security.player_untrusted"));
    }

    /** What a player may do in one short line: the permissions themselves if they fit, otherwise how many. */
    static Component accessSummary(PolicySnapshot.PlayerEntry player, int maxWidth, ToIntFunction<String> width) {
        if (!player.trusted()) return Component.translatable("screen.ae2security.access.none");
        long granted = Permission.editable().stream().filter(permission -> permission.in(player.permissions())).count();
        if (granted == 0) return Component.translatable("screen.ae2security.access.view");
        if (granted == Permission.editable().size()) return Component.translatable("screen.ae2security.access.full");
        var names = names(player.permissions(), false);
        return width.applyAsInt(names.getString()) <= maxWidth ? names
                : Component.translatable("screen.ae2security.access.count", granted);
    }

    /** The granted permissions in the order of the switches, optionally with the View that trust always includes. */
    private static Component names(int mask, boolean withView) {
        var names = new ArrayList<Component>();
        if (withView) names.add(Component.translatable(PermissionSwitch.key(Permission.VIEW)));
        for (var permission : Permission.editable()) {
            if (permission.in(mask)) names.add(Component.translatable(PermissionSwitch.key(permission)));
        }
        return ComponentUtils.formatList(names, Component.literal(", "));
    }

    static Component denial(DenialLog.Entry entry) {
        var what = Component.translatable("screen.ae2security.denial."
                + entry.permission().name().toLowerCase(Locale.ROOT), entry.name());
        return entry.count() == 1 ? what : Component.translatable("screen.ae2security.denial.repeated", what, entry.count());
    }

    /** A rough age, in the largest unit that fits. */
    static Component age(long millis) {
        long minutes = Math.max(0, millis) / 60_000;
        if (minutes == 0) return Component.translatable("screen.ae2security.age.now");
        if (minutes < 60) return Component.translatable("screen.ae2security.age.minutes", minutes);
        if (minutes < 24 * 60) return Component.translatable("screen.ae2security.age.hours", minutes / 60);
        return Component.translatable("screen.ae2security.age.days", minutes / (24 * 60));
    }

    /** The first candidate no wider than {@code maxWidth}, or the last one when none fits. */
    static String firstThatFits(List<String> candidates, int maxWidth, ToIntFunction<String> width) {
        for (var candidate : candidates) {
            if (width.applyAsInt(candidate) <= maxWidth) return candidate;
        }
        return candidates.get(candidates.size() - 1);
    }

    /** The access panel's message for an edit result: failures only, as a saved change needs no note. */
    static String editFailureKey(PolicyEditResult.Result result) {
        if (result == null || result == PolicyEditResult.Result.APPLIED) return null;
        return "screen.ae2security.edit_result." + result.name().toLowerCase(Locale.ROOT);
    }
}
