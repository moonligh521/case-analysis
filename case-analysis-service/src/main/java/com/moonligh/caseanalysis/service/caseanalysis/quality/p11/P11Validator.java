package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import java.util.List;

public interface P11Validator {
    String name();

    List<P11QualityIssue> validate(P11ValidationContext context);
}
