package dev.ae2security.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class NetworkClaimTest {
    private static final UUID ME = UUID.randomUUID();
    private static final UUID PARTNER = UUID.randomUUID();
    private static final UUID RIVAL = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    @Test
    void aNetworkWithoutARecordedBuilderIsOpen() {
        assertTrue(NetworkClaim.leads(Map.of(), Set.of(ME)));
    }

    @Test
    void theLargestBuilderLeadsAndATieDoesNot() {
        assertTrue(NetworkClaim.leads(Map.of(ME, 3, RIVAL, 2), Set.of(ME)));
        assertFalse(NetworkClaim.leads(Map.of(ME, 2, RIVAL, 2), Set.of(ME)));
        assertFalse(NetworkClaim.leads(Map.of(ME, 1, RIVAL, 2), Set.of(ME)));
        assertFalse(NetworkClaim.leads(Map.of(RIVAL, 1), Set.of(ME)));
    }

    @Test
    void rivalsAreComparedOneByOneNotTogether() {
        assertTrue(NetworkClaim.leads(Map.of(ME, 3, RIVAL, 2, OTHER, 2), Set.of(ME)));
    }

    @Test
    void theClaimantsCountTogether() {
        assertTrue(NetworkClaim.leads(Map.of(ME, 1, PARTNER, 2, RIVAL, 2), Set.of(ME, PARTNER)));
        assertTrue(NetworkClaim.leads(Map.of(PARTNER, 1), Set.of(ME, PARTNER)));
    }
}
