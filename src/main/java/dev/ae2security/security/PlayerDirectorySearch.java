package dev.ae2security.security;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import dev.ae2security.network.PlayerSearchResult;
import dev.ae2security.network.PolicySnapshot;

/** World-local name order. Trust and permissions are always read from the current policy. */
public final class PlayerDirectorySearch {
    private record Entry(UUID id, String name, String folded, String uuid) {
        Entry(UUID id, String name) {
            this(id, name, name.toLowerCase(Locale.ROOT), id.toString());
        }

        boolean matches(String filter) {
            return filter.isEmpty() || folded.contains(filter) || uuid.contains(filter);
        }
    }

    private static final Comparator<Entry> ORDER = Comparator.comparing(Entry::name, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Entry::id);
    private final ArrayList<Entry> ordered;
    private final Map<UUID, String> names;

    public PlayerDirectorySearch(Map<UUID, String> names) {
        this.names = names;
        ordered = new ArrayList<>(names.size());
        names.forEach((id, name) -> ordered.add(new Entry(id, name)));
        ordered.sort(ORDER);
    }

    void update(UUID id, String previous, String name) {
        if (previous != null) ordered.remove(Collections.binarySearch(ordered, new Entry(id, previous), ORDER));
        var entry = new Entry(id, name);
        ordered.add(-1 - Collections.binarySearch(ordered, entry, ORDER), entry);
    }

    public PlayerSearchResult search(int menuId, int sequence, SecurityPolicy policy, String query, int page) {
        if (page < 0 || query.length() > 64) throw new IllegalArgumentException("Invalid directory query");
        var filter = query.toLowerCase(Locale.ROOT);
        long first = (long) page * PlayerSearchResult.PAGE_SIZE;
        var rows = new ArrayList<PolicySnapshot.PlayerEntry>(PlayerSearchResult.PAGE_SIZE);

        // A trusted UUID can predate the directory. Include it once, under its UUID until it next joins.
        var trusted = new ArrayList<Entry>();
        int missing = 0;
        for (var id : policy.trusted().keySet()) {
            var name = names.get(id);
            if (name == null) missing++;
            var entry = new Entry(id, name == null ? id.toString() : name);
            if (entry.matches(filter)) trusted.add(entry);
        }
        trusted.sort(ORDER);
        for (long i = first; i < trusted.size() && rows.size() < PlayerSearchResult.PAGE_SIZE; i++) {
            var entry = trusted.get((int) i);
            rows.add(new PolicySnapshot.PlayerEntry(entry.id(), entry.name(), true, policy.permissions(entry.id())));
        }
        int total = trusted.size();
        for (var entry : ordered) {
            // An unfiltered page already has an exact count. Stop as soon as its six rows are filled.
            if (filter.isEmpty() && rows.size() == PlayerSearchResult.PAGE_SIZE) {
                total = ordered.size() + missing - (names.containsKey(policy.owner()) ? 1 : 0);
                break;
            }
            if (entry.id().equals(policy.owner()) || policy.trusted().containsKey(entry.id())
                    || !entry.matches(filter)) continue;
            if (total >= first && rows.size() < PlayerSearchResult.PAGE_SIZE) {
                rows.add(new PolicySnapshot.PlayerEntry(entry.id(), entry.name(), false, 0));
            }
            total++;
        }
        return new PlayerSearchResult(menuId, sequence, page, total, false, rows);
    }
}
