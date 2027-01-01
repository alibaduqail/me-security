package dev.ae2security.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;

import dev.ae2security.network.PolicyEditResult;
import dev.ae2security.network.PolicySnapshot;
import dev.ae2security.security.Permission;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

class SecurityScreenTextTest {
    private static PolicySnapshot.PlayerEntry player(boolean trusted, int permissions) {
        return new PolicySnapshot.PlayerEntry(new UUID(1, 1), "Guest", trusted, permissions, false);
    }

    private static String summary(PolicySnapshot.PlayerEntry player, int maxWidth) {
        return key(SecurityScreenText.accessSummary(player, maxWidth, String::length));
    }

    private static String key(Component component) {
        return component.getContents() instanceof TranslatableContents text ? text.getKey() : component.getString();
    }

    @Test
    void accessIsNamedWhenItFitsAndCountedOtherwise() {
        int two = Permission.VIEW.bit() | Permission.INSERT.bit() | Permission.CRAFT.bit();
        assertEquals("screen.ae2security.access.none", summary(player(false, 0), 100));
        assertEquals("screen.ae2security.access.view", summary(player(true, Permission.VIEW.bit()), 100));
        assertEquals("screen.ae2security.access.full", summary(player(true, Permission.ALL), 100));
        assertEquals("screen.ae2security.access.count", summary(player(true, two), 10));
        var named = SecurityScreenText.accessSummary(player(true, two), 1_000, String::length).getString()
                .toLowerCase(java.util.Locale.ROOT); // a key or its English text, depending on what ran before
        assertTrue(named.indexOf("insert") >= 0 && named.indexOf("insert") < named.indexOf("craft"), named);
        assertFalse(named.contains("view"), "View comes with trust and is not worth the space");
    }

    @Test
    void agesUseTheLargestUnitThatFits() {
        assertEquals("screen.ae2security.age.now", key(SecurityScreenText.age(-5)));
        assertEquals("screen.ae2security.age.now", key(SecurityScreenText.age(59_999)));
        assertEquals("screen.ae2security.age.minutes", key(SecurityScreenText.age(60_000)));
        assertEquals("screen.ae2security.age.minutes", key(SecurityScreenText.age(3_599_999)));
        assertEquals("screen.ae2security.age.hours", key(SecurityScreenText.age(3_600_000)));
        assertEquals("screen.ae2security.age.days", key(SecurityScreenText.age(86_400_000L * 40)));
    }

    @Test
    void transferPromptFallsBackToShorterFormsThatFit() {
        var forms = java.util.List.of("Type Alex_Builder to confirm", "Type Alex_Builder", "Alex_Builder");
        java.util.function.ToIntFunction<String> width = String::length;

        assertEquals("Type Alex_Builder to confirm", SecurityScreenText.firstThatFits(forms, 40, width));
        assertEquals("Type Alex_Builder", SecurityScreenText.firstThatFits(forms, 20, width));
        assertEquals("Alex_Builder", SecurityScreenText.firstThatFits(forms, 12, width));
        assertEquals("Alex_Builder", SecurityScreenText.firstThatFits(forms, 3, width),
                "the last form is kept, for the caller to clip, when nothing fits");
    }

    @Test
    void onlyFailedEditsGetAStatusLine() {
        assertNull(SecurityScreenText.editFailureKey(null));
        assertNull(SecurityScreenText.editFailureKey(PolicyEditResult.Result.APPLIED),
                "a saved change shows in the switches, not as a \"Changes saved\" note");
        assertEquals("screen.ae2security.edit_result.refresh",
                SecurityScreenText.editFailureKey(PolicyEditResult.Result.REFRESH));
        assertEquals("screen.ae2security.edit_result.denied",
                SecurityScreenText.editFailureKey(PolicyEditResult.Result.DENIED));
        assertEquals("screen.ae2security.edit_result.invalid",
                SecurityScreenText.editFailureKey(PolicyEditResult.Result.INVALID));
    }
}
