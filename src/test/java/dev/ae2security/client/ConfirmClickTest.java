package dev.ae2security.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ConfirmClickTest {
    private final ConfirmClick confirm = new ConfirmClick();

    private void wait(int ticks) {
        for (int i = 0; i < ticks; i++) confirm.tick();
    }

    @Test
    void theSecondClickConfirms() {
        assertFalse(confirm.click());
        assertTrue(confirm.armed());
        wait(ConfirmClick.MIN_TICKS);
        assertTrue(confirm.click());
        assertFalse(confirm.armed(), "and the next removal asks again");
    }

    @Test
    void anAccidentalDoubleClickOnlyAsks() {
        confirm.click();
        wait(ConfirmClick.MIN_TICKS - 1);
        assertFalse(confirm.click());
        assertTrue(confirm.armed());
    }

    @Test
    void anUnansweredQuestionLapsesOnce() {
        confirm.click();
        wait(ConfirmClick.MAX_TICKS);
        assertTrue(confirm.armed());
        assertTrue(confirm.tick(), "the screen has to redraw the button");
        assertFalse(confirm.armed());
        assertFalse(confirm.tick());
        assertFalse(confirm.click(), "a late click asks from the start");
    }

    @Test
    void choosingSomethingElseWithdrawsTheQuestion() {
        confirm.click();
        confirm.reset();
        assertFalse(confirm.armed());
    }
}
