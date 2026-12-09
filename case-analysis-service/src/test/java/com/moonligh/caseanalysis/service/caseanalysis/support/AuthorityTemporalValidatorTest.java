package com.moonligh.caseanalysis.service.caseanalysis.support;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class AuthorityTemporalValidatorTest {

    private final AuthorityTemporalValidator validator = new AuthorityTemporalValidator();

    @Test
    void validExpiredUnknownAndHistoricallyValid() {
        LocalDate at = LocalDate.of(2024, 6, 1);
        assertEquals(
                AuthorityTemporalValidator.Result.VALID,
                validator.validate(LocalDate.of(2020, 1, 1), LocalDate.of(2026, 1, 1), at));
        assertEquals(
                AuthorityTemporalValidator.Result.EXPIRED,
                validator.validate(LocalDate.of(2010, 1, 1), LocalDate.of(2020, 1, 1), at));
        assertEquals(AuthorityTemporalValidator.Result.UNKNOWN, validator.validate(null, null, at));
        assertEquals(
                AuthorityTemporalValidator.Result.VALID,
                validator.validate(LocalDate.of(2018, 1, 1), LocalDate.of(2024, 12, 31), at));
    }
}
