package com.moonligh.caseanalysis.service.caseanalysis.support;

import java.time.LocalDate;
import org.springframework.stereotype.Component;

/** 按争议发生时间判断法源有效性。未知有效期不能自动通过关键命题。 */
@Component
public class AuthorityTemporalValidator {

    public enum Result {
        VALID,
        EXPIRED,
        UNKNOWN
    }

    public Result validate(LocalDate effectiveFrom, LocalDate effectiveTo, LocalDate applicabilityAt) {
        if (applicabilityAt == null) {
            return Result.UNKNOWN;
        }
        if (effectiveFrom == null && effectiveTo == null) {
            return Result.UNKNOWN;
        }
        if (effectiveFrom != null && applicabilityAt.isBefore(effectiveFrom)) {
            return Result.EXPIRED;
        }
        if (effectiveTo != null && applicabilityAt.isAfter(effectiveTo)) {
            return Result.EXPIRED;
        }
        return Result.VALID;
    }
}
