package com.moonligh.caseanalysis.infra.causecatalog;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import lombok.extern.log4j.Log4j2;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.yaml.snakeyaml.Yaml;

@Log4j2
@Component
public class CauseAliasCatalog {

    private static final String RESOURCE = "causecatalog/cause-aliases.yml";

    private final Map<String, List<String>> byCode;

    public CauseAliasCatalog() {
        this(loadDefault());
    }

    CauseAliasCatalog(Map<String, List<String>> byCode) {
        this.byCode = byCode == null ? Map.of() : Map.copyOf(byCode);
    }

    public List<String> aliasesFor(CaseCauseEntry entry, CaseCauseCatalog catalog) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        CaseCauseEntry cur = entry;
        int guard = 0;
        while (cur != null && guard++ < 16) {
            List<String> own = byCode.get(cur.code());
            if (own != null) {
                out.addAll(own);
            }
            if (cur.parentId() == null || catalog == null) {
                break;
            }
            cur = catalog.findById(cur.parentId()).orElse(null);
        }
        return new ArrayList<>(out);
    }

    private static Map<String, List<String>> loadDefault() {
        try {
            ClassPathResource res = new ClassPathResource(RESOURCE);
            if (!res.exists()) {
                return Map.of();
            }
            try (InputStream in = res.getInputStream()) {
                Object loaded = new Yaml().load(in);
                if (!(loaded instanceof Map<?, ?> raw)) {
                    return Map.of();
                }
                Map<String, List<String>> out = new LinkedHashMap<>();
                for (Map.Entry<?, ?> e : raw.entrySet()) {
                    if (e.getKey() == null) {
                        continue;
                    }
                    String code = String.valueOf(e.getKey());
                    if (!StringUtils.hasText(code) || !(e.getValue() instanceof List<?> list)) {
                        continue;
                    }
                    List<String> aliases = new ArrayList<>();
                    for (Object a : list) {
                        if (a != null && StringUtils.hasText(String.valueOf(a))) {
                            aliases.add(String.valueOf(a).trim());
                        }
                    }
                    out.put(code, List.copyOf(aliases));
                }
                return out;
            }
        } catch (Exception e) {
            log.error("案由别名配置加载失败，将仅用案由名特征: {}", e.getMessage());
            return Map.of();
        }
    }
}
