package biohealthy.services;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TotpTest {
    private static final String SECRET = "JBSWY3DPEHPK3PXP";

    @Test
    void acceptsTwoStepsOfClockDriftButRejectsThree() {
        long currentStep = 100_000L;
        long nowMillis = currentStep * Totp.STEP_MILLIS;

        assertEquals(currentStep - 2, Totp.verify(
                SECRET, Totp.code(SECRET, currentStep - 2), nowMillis, -1));
        assertEquals(currentStep + 2, Totp.verify(
                SECRET, Totp.code(SECRET, currentStep + 2), nowMillis, -1));
        assertEquals(-1, Totp.verify(
                SECRET, Totp.code(SECRET, currentStep - 3), nowMillis, -1));
        assertEquals(-1, Totp.verify(
                SECRET, Totp.code(SECRET, currentStep + 3), nowMillis, -1));
    }

    @Test
    void stillRejectsPreviouslyUsedSteps() {
        long currentStep = 100_000L;
        long nowMillis = currentStep * Totp.STEP_MILLIS;

        assertEquals(-1, Totp.verify(
                SECRET, Totp.code(SECRET, currentStep), nowMillis, currentStep));
    }
}
