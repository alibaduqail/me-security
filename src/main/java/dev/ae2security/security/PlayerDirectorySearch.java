package dev.ae2security.security;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import dev.ae2security.network.PlayerFilter;
import dev.ae2security.network.PlayerSearchRequest;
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

    /**
     * One page of the players the filter lets through, trusted players first.
     *
     * @param online the players on the server right now
     */
    public PlayerSearchResult search(PlayerSearchRequest request, SecurityPolicy policy, Set<UUID> online) {
        var query = request.query();
        int page = request.page();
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
            if (request.filter() == PlayerFilter.ONLINE && !online.contains(id)) continue;
            var entry = new Entry(id, name == null ? id.toString() : name);
            if (entry.matches(filter)) trusted.add(entry);
        }
        trusted.sort(ORDER);
        for (long i = first; i < trusted.size() && rows.size() < PlayerSearchResult.PAGE_SIZE; i++) {
            var entry = trusted.get((int) i);
            rows.add(new PolicySnapshot.PlayerEntry(entry.id(), entry.name(), true, policy.permissions(entry.id()),
                    online.contains(entry.id())));
        }
        int total = trusted.size();
        List<Entry> others = switch (request.filter()) {
            case TRUSTED -> List.of();
            case ONLINE -> known(online);
            case ALL -> ordered;
        };
        for (var entry : others) {
            // An unfiltered page of everyone already has an exact count. Stop as soon as its rows are filled.
            if (others == ordered && filter.isEmpty() && rows.size() == PlayerSearchResult.PAGE_SIZE) {
                total = ordered.size() + missing - (names.containsKey(policy.owner()) ? 1 : 0);
                break;
            }
            if (entry.id().equals(policy.owner()) || policy.trusted().containsKey(entry.id())
                    || !entry.matches(filter)) continue;
            if (total >= first && rows.size() < PlayerSearchResult.PAGE_SIZE) {
                rows.add(new PolicySnapshot.PlayerEntry(entry.id(), entry.name(), false, 0, online.contains(entry.id())));
            }
            total++;
        }
        return new PlayerSearchResult(request.menuId(), request.sequence(), page, total, false, rows);
    }

    private List<Entry> known(Set<UUID> ids) {
        var entries = new ArrayList<Entry>(ids.size());
        for (var id : ids) {
            var name = names.get(id);
            if (name != null) entries.add(new Entry(id, name));
        }
        entries.sort(ORDER);
        return entries;
    }
}
