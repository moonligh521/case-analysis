package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Resolves core and incremental rule packs in deterministic order. */
@Component
public class DomainRulePackRegistry {
    private static final List<String> ORDER =
            List.of("CONTRACT_CORE", "TORT_CORE", "SALE", "SERVICE", "PERSONAL_INJURY", "PREMISES");
    private static final Set<String> ENHANCEMENTS =
            Set.of("SALE", "SERVICE", "PERSONAL_INJURY", "PREMISES");
    private static final Set<String> CONTRACT_ENHANCEMENTS = Set.of("SALE", "SERVICE");
    private static final Set<String> TORT_ENHANCEMENTS = Set.of("PERSONAL_INJURY", "PREMISES");

    private final Map<String, DomainRulePack> packs;

    public DomainRulePackRegistry() {
        this(loadResources(new ObjectMapper()));
    }

    DomainRulePackRegistry(Map<String, DomainRulePack> packs) {
        this.packs = Map.copyOf(packs);
    }

    public static DomainRulePackRegistry loadDefaults() {
        return new DomainRulePackRegistry();
    }

    public List<DomainRulePack> resolve(String domain, Collection<String> scenarios) {
        return resolveWithNotices(domain, scenarios).packs();
    }

    public Resolution resolveWithNotices(String domain, Collection<String> scenarios) {
        String normalizedDomain = normalize(domain);
        List<String> requested = scenarios == null
                ? List.of()
                : scenarios.stream().filter(java.util.Objects::nonNull).map(DomainRulePackRegistry::normalize).toList();
        List<String> selected = new ArrayList<>();
        if ("CONTRACT".equals(normalizedDomain) || "MIXED".equals(normalizedDomain)) {
            selected.add("CONTRACT_CORE");
        }
        if ("TORT".equals(normalizedDomain) || "MIXED".equals(normalizedDomain)) {
            selected.add("TORT_CORE");
        }
        Set<String> allowedEnhancements = switch (normalizedDomain) {
            case "CONTRACT" -> CONTRACT_ENHANCEMENTS;
            case "TORT" -> TORT_ENHANCEMENTS;
            case "MIXED" -> ENHANCEMENTS;
            default -> Set.of();
        };
        for (String code : ORDER) {
            if (allowedEnhancements.contains(code) && requested.contains(code)) {
                selected.add(code);
            }
        }
        List<String> notices = new ArrayList<>(requested.stream()
                .filter(code -> !ENHANCEMENTS.contains(code))
                .filter(code -> !Set.of("CONTRACT", "TORT", "MIXED", "UNRESOLVED").contains(code))
                .map(code -> "未加载专项增强规则：" + code)
                .distinct()
                .toList());
        boolean hasContractEnhancement = selected.stream().anyMatch(CONTRACT_ENHANCEMENTS::contains);
        boolean hasTortEnhancement = selected.stream().anyMatch(TORT_ENHANCEMENTS::contains);
        if (notices.isEmpty()) {
            if ("CONTRACT".equals(normalizedDomain) && !hasContractEnhancement) {
                notices.add("未加载专项增强规则");
            } else if ("TORT".equals(normalizedDomain) && !hasTortEnhancement) {
                notices.add("未加载专项增强规则");
            } else if ("MIXED".equals(normalizedDomain)) {
                if (!hasContractEnhancement) notices.add("未加载合同专项增强规则");
                if (!hasTortEnhancement) notices.add("未加载侵权专项增强规则");
            }
        }
        return new Resolution(
                selected.stream().distinct().map(packs::get).filter(java.util.Objects::nonNull).toList(),
                List.copyOf(notices));
    }

    private static Map<String, DomainRulePack> loadResources(ObjectMapper mapper) {
        Map<String, DomainRulePack> loaded = new LinkedHashMap<>();
        for (String code : ORDER) {
            String path = "caseanalysis/rules/v1/" + code.toLowerCase(Locale.ROOT) + ".json";
            try (InputStream input = DomainRulePackRegistry.class.getClassLoader().getResourceAsStream(path)) {
                if (input == null) {
                    throw new IllegalStateException("缺少 P03 规则资源：" + path);
                }
                ResourcePack resource = mapper.readValue(input, ResourcePack.class);
                loaded.put(resource.code(), new StaticDomainRulePack(resource.code(), resource.version(), resource.elements()));
            } catch (Exception e) {
                throw new IllegalStateException("无法加载 P03 规则资源：" + path, e);
            }
        }
        return loaded;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    public record Resolution(List<DomainRulePack> packs, List<String> notices) {}

    private record ResourcePack(String code, String version, List<ElementRule> elements) {}
}
