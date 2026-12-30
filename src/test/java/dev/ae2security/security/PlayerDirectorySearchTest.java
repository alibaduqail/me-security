package dev.ae2security.security;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import dev.ae2security.network.PlayerFilter;
import dev.ae2security.network.PlayerSearchRequest;
import dev.ae2security.network.PlayerSearchResult;
import dev.ae2security.network.PolicySnapshot;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class PlayerDirectorySearchTest {
    private static PlayerSearchResult search(PlayerDirectorySearch index, int menu, int sequence, SecurityPolicy policy,
            String query, int page) {
        return index.search(new PlayerSearchRequest(menu, sequence, query, page, PlayerFilter.ALL), policy, Set.of());
    }

    private static PlayerSearchResult search(SecuritySavedData data, int menu, int sequence, SecurityPolicy policy,
            String query, int page) {
        return data.searchPlayers(new PlayerSearchRequest(menu, sequence, query, page, PlayerFilter.ALL), policy, Set.of());
    }

    @Test
    void filtersKeepTrustedFirstAndMarkWhoIsOnline() {
        var owner = new UUID(9, 9);
        var friend = new UUID(1, 1);
        var away = new UUID(1, 2);
        var guest = new UUID(1, 3);
        var stranger = new UUID(1, 4);
        var index = new PlayerDirectorySearch(Map.of(owner, "Owner", friend, "Zed", away, "Away", guest, "Amy",
                stranger, "Bob"));
        var policy = SecurityPolicy.create(owner).trust(owner, friend, Permission.INSERT.bit()).trust(owner, away, 0);
        var online = Set.of(owner, friend, guest);

        var trusted = index.search(new PlayerSearchRequest(1, 1, "", 0, PlayerFilter.TRUSTED), policy, online);
        assertEquals(List.of(away, friend), ids(trusted));
        assertEquals(2, trusted.total());
        assertFalse(trusted.players().get(0).online());
        assertTrue(trusted.players().get(1).online());

        var present = index.search(new PlayerSearchRequest(1, 2, "", 0, PlayerFilter.ONLINE), policy, online);
        assertEquals(List.of(friend, guest), ids(present), "trusted first, never the owner, never anyone offline");
        assertEquals(2, present.total());
        assertTrue(present.players().stream().allMatch(PolicySnapshot.PlayerEntry::online));

        var everyone = index.search(new PlayerSearchRequest(1, 3, "", 0, PlayerFilter.ALL), policy, online);
        assertEquals(List.of(away, friend, guest, stranger), ids(everyone));
        assertEquals(List.of(guest), ids(index.search(
                new PlayerSearchRequest(1, 4, "am", 0, PlayerFilter.ONLINE), policy, online)));
        assertEquals(0, index.search(new PlayerSearchRequest(1, 5, "am", 0, PlayerFilter.TRUSTED), policy, online).total());
    }

    @Test
    void searchesBeyondTheOldSnapshotLimitByNameAndUuid() {
        var owner = UUID.randomUUID();
        var target = UUID.randomUUID();
        var policy = SecurityPolicy.create(owner);
        var players = new HashMap<UUID, String>();
        players.put(owner, "Owner");
        for (int i = 0; i < 9_000; i++) players.put(UUID.randomUUID(), "Player" + i);
        players.put(target, "NeedleAtTheEnd");

        var index = new PlayerDirectorySearch(players);
        var byName = search(index, 1, 7, policy, "needle", 0);
        assertEquals(1, byName.total());
        assertEquals(target, byName.players().getFirst().id());
        var byUuid = search(index, 1, 8, policy,
                target.toString().substring(0, 12), 0);
        assertEquals(target, byUuid.players().getFirst().id());
        assertEquals(6, search(index, 1, 9, policy,
                "player", 0).players().size());
        assertEquals(9_000, search(index, 1, 10, policy,
                "player", 0).total());
    }

    @Test
    void trustedEntriesSortFirstAndPagesAreStable() {
        var owner = new UUID(9, 9);
        var zed = new UUID(1, 50);
        var amy = new UUID(1, 51);
        var names = new LinkedHashMap<UUID, String>();
        names.put(owner, "Owner");
        names.put(zed, "Zed");
        names.put(amy, "amy");
        // Identical names straddle every page boundary, so only the UUID tie-break keeps pages apart.
        for (int i = 0; i < 14; i++) names.put(new UUID(1, i), i % 2 == 0 ? "Same" : "same");
        var policy = SecurityPolicy.create(owner)
                .trust(owner, zed, Permission.VIEW.bit())
                .trust(owner, amy, Permission.ALL);

        var expected = new ArrayList<UUID>(List.of(amy, zed));
        for (int i = 0; i < 14; i++) expected.add(new UUID(1, i));

        // The same directory in two different iteration orders must page identically.
        var reversed = new LinkedHashMap<UUID, String>();
        new ArrayList<>(names.keySet()).reversed().forEach(id -> reversed.put(id, names.get(id)));
        var hashed = new HashMap<>(names);

        var index = new PlayerDirectorySearch(names);
        var seen = new ArrayList<UUID>();
        for (int page = 0; page < 3; page++) {
            var result = search(index, 1, page, policy, "", page);
            assertEquals(16, result.total());
            assertEquals(page, result.page());
            assertEquals(result.players(),
                    search(new PlayerDirectorySearch(reversed), 1, page, policy, "", page).players());
            assertEquals(result.players(),
                    search(new PlayerDirectorySearch(hashed), 1, page, policy, "", page).players());
            result.players().forEach(entry -> seen.add(entry.id()));
        }

        assertEquals(expected, seen, "pages must partition the sorted directory without overlap or gaps");
        assertEquals(16, new HashSet<>(seen).size());
        assertFalse(seen.contains(owner));
        var first = search(index, 1, 1, policy, "", 0).players();
        assertTrue(first.get(0).trusted() && first.get(1).trusted());
        assertEquals(Permission.ALL, first.get(0).permissions());
        assertFalse(first.get(2).trusted());
        assertTrue(search(index, 1, 1, policy, "", 3).players().isEmpty());
    }

    @Test
    void liveDirectoryReflectsRenamesTrustAndMissingNamesWithoutDuplicates() {
        var data = new SecuritySavedData();
        var owner = new UUID(1, 1);
        var friend = new UUID(1, 2);
        var other = new UUID(1, 3);
        var unknown = new UUID(1, 4);
        var policy = SecurityPolicy.create(owner);
        data.rememberPlayer(owner, "Owner");
        data.rememberPlayer(friend, "Zoe");
        data.rememberPlayer(other, "Ben");
        assertEquals(List.of(other, friend), ids(search(data, 1, 1, policy, "", 0)));
        data.rememberPlayer(friend, "Ada");
        assertEquals(List.of(friend, other), ids(search(data, 1, 2, policy, "", 0)));
        assertEquals(0, search(data, 1, 3, policy, "Zoe", 0).total());
        policy = policy.trust(owner, unknown, 1).trust(owner, other, 1);
        assertEquals(List.of(unknown, other, friend), ids(search(data, 1, 4, policy, "", 0)));
        data.rememberPlayer(unknown, "Will");
        assertEquals(List.of(other, unknown, friend), ids(search(data, 1, 5, policy, "", 0)));
        assertEquals(List.of(unknown), ids(search(data, 1, 6, policy, unknown.toString(), 0)));
    }

    @Test
    void restoredIndexCountsUnknownTrustedPlayersEvenWhenTheFirstPageIsFull() {
        var data = new SecuritySavedData();
        var owner = new UUID(3, 1);
        var unknown = new UUID(3, 2);
        var policy = SecurityPolicy.create(owner).trust(owner, unknown, Permission.ALL);
        for (int i = 0; i < 12; i++) data.rememberPlayer(new UUID(4, i), "Player" + i);
        var restored = SecuritySavedData.load(data.save(new CompoundTag(), RegistryAccess.EMPTY),
                RegistryAccess.EMPTY);
        var page = search(restored, 1, 1, policy, "", 0);
        assertEquals(13, page.total());
        assertEquals(unknown, page.players().getFirst().id());
        assertEquals(1, search(restored, 1, 2, policy, "", 2).players().size());
        restored.rememberPlayer(owner, "Owner");
        restored.rememberPlayer(unknown, "Known");
        assertEquals(13, search(restored, 1, 3, policy, "", 0).total());
        assertEquals("Known", search(restored, 1, 4, policy, "", 0).players().getFirst().name());
    }

    @Test
    void largeDirectoryReturnsOnlyOneBoundedPage() {
        var owner = UUID.randomUUID();
        var players = new HashMap<UUID, String>();
        players.put(owner, "Owner");
        for (int i = 0; i < 50_000; i++) players.put(UUID.randomUUID(), "Player" + i);
        var policy = SecurityPolicy.create(owner);
        var sorted = players.entrySet().stream()
                .filter(entry -> !entry.getKey().equals(owner))
                .sorted(Map.Entry.<UUID, String>comparingByValue(String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(Map.Entry.comparingByKey()))
                .map(Map.Entry::getKey)
                .toList();
        int size = PlayerSearchResult.PAGE_SIZE;

        var index = new PlayerDirectorySearch(players);
        long start = System.nanoTime();
        var page = assertTimeout(Duration.ofSeconds(5),
                () -> search(index, 1, 1, policy, "player", 0));
        long milliseconds = (System.nanoTime() - start) / 1_000_000;
        System.out.println("DIRECTORY_STRESS: 50000_entries_page_ms=" + milliseconds);

        assertEquals(50_000, page.total());
        assertEquals(sorted.subList(0, size), ids(page), "the page is exactly the first six of the full order");

        // Deep, final and out-of-range pages are bounded the same way.
        int deep = 4_000;
        assertEquals(sorted.subList(deep * size, (deep + 1) * size),
                ids(search(index, 1, 2, policy, "", deep)));
        int last = (50_000 - 1) / size;
        var tail = search(index, 1, 3, policy, "", last);
        assertEquals(sorted.subList(last * size, 50_000), ids(tail));
        assertEquals(50_000 - last * size, tail.players().size());
        var beyond = search(index, 1, 4, policy, "", last + 1);
        assertTrue(beyond.players().isEmpty());
        assertEquals(50_000, beyond.total());
    }

    private static List<UUID> ids(PlayerSearchResult result) {
        return result.players().stream().map(PolicySnapshot.PlayerEntry::id).toList();
    }
}
