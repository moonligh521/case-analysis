package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.DomainRulePackRegistry;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ValidatorElementCodeVocabularyTest {
    @Test
    void validatorCodesAreSubsetOfSixProductionRulePacks() {
        Set<String> production = DomainRulePackRegistry.loadDefaults()
                .resolve("MIXED", List.of("SALE", "SERVICE", "PERSONAL_INJURY", "PREMISES"))
                .stream()
                .flatMap(pack -> pack.elements().stream())
                .map(rule -> rule.elementCode())
                .collect(Collectors.toSet());

        Set<String> registered = java.util.Arrays.stream(CanonicalElementCode.values())
                .map(CanonicalElementCode::code).collect(Collectors.toSet());
        assertTrue(production.containsAll(registered));
        assertTrue(registered.containsAll(ContractLogicValidator.referencedElementCodes().stream()
                .map(CanonicalElementCode::code).toList()));
        assertTrue(registered.containsAll(TortLogicValidator.referencedElementCodes().stream()
                .map(CanonicalElementCode::code).toList()));
    }

    @Test
    void validatorsDoNotPassHardCodedElementCodeStrings() throws Exception {
        for (String file : List.of("ContractLogicValidator.java", "TortLogicValidator.java")) {
            String source = Files.readString(Path.of(
                    "src/main/java/com/moonligh/caseanalysis/service/caseanalysis/quality/p11/" + file));
            assertTrue(!source.matches("(?s).*P11ValidationSupport\\.code\\([^\\n]+,\\s*\"[A-Z_]+\".*"));
        }
    }
}
