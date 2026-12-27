package dev.ae2security.client;

/**
 * Asks for a second click before something the owner cannot simply undo: trusting a player again does not bring
 * their permissions back. An accidental double click never confirms, and an unanswered question lapses.
 */
final class ConfirmClick {
    /** A second click sooner than this belongs to the first. */
    static final int MIN_TICKS = 6;
    static final int MAX_TICKS = 80;
    private int age = -1;

    boolean armed() {
        return age >= 0;
    }

    /** Whether this click confirms. The first one only asks. */
    boolean click() {
        if (!armed()) {
            age = 0;
            return false;
        }
        if (age < MIN_TICKS) return false;
        age = -1;
        return true;
    }

    /** Returns true when the question has just lapsed. */
    boolean tick() {
        if (!armed() || ++age <= MAX_TICKS) return false;
        age = -1;
        return true;
    }

    void reset() {
        age = -1;
    }
}
