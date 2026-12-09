package com.moonligh.caseanalysis.service.caseanalysis.authority;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueProfile;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueType;
import jakarta.annotation.PostConstruct;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 合同争点规则目录：优先已发布 DB；空库时 classpath 种子并尝试落库。
 */
@Slf4j
@Component
@org.springframework.context.annotation.DependsOn("legalAuthorityCatalog")
public class ContractIssueRuleCatalog {

    public static final String RESOURCE = "caseanalysis/p04/contract-issue-rules.json";

    private final ObjectMapper objectMapper;
    private AuthorityCatalogStore store;
    private LegalAuthorityCatalog authorityCatalog;

    private volatile String catalogVersion = "unset";
    private volatile String source = "none";
    private volatile List<ContractIssueRule> rules = List.of();

    public ContractIssueRuleCatalog(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Autowired(required = false)
    public void setStore(AuthorityCatalogStore store) {
        this.store = store;
    }

    @Autowired(required = false)
    public void setAuthorityCatalog(LegalAuthorityCatalog authorityCatalog) {
        this.authorityCatalog = authorityCatalog;
    }

    @PostConstruct
    public void load() {
        reload();
    }

    public synchronized void reload() {
        if (tryLoadFromDb()) {
            return;
        }
        List<ContractIssueRule> classpath = loadClasspathRules();
        replace(classpath, catalogVersion, "classpath");
        if (store != null && !classpath.isEmpty()) {
            List<LegalAuthorityArticle> articles =
                    authorityCatalog == null ? List.of() : authorityCatalog.all();
            String version = catalogVersion;
            if (!store.hasPublishedContent() && !articles.isEmpty()) {
                store.seedPublishedRelease(version, articles, classpath);
            } else if (store.hasPublishedContent()) {
                // 文章已 seed、规则未写：补种规则到已发布版本
                Optional<String> ver = store.findPublishedVersion();
                if (ver.isPresent() && store.loadPublishedRules(ver.get()).isEmpty()) {
                    store.seedPublishedRelease(ver.get(), articles, classpath);
                }
            }
            tryLoadFromDb();
        }
    }

    private boolean tryLoadFromDb() {
        if (store == null) {
            return false;
        }
        Optional<String> ver = store.findPublishedVersion();
        if (ver.isEmpty()) {
            return false;
        }
        List<ContractIssueRule> loaded = store.loadPublishedRules(ver.get());
        if (loaded.isEmpty()) {
            return false;
        }
        replace(loaded, ver.get(), "db:" + ver.get());
        return true;
    }

    private List<ContractIssueRule> loadClasspathRules() {
        List<ContractIssueRule> loaded = new ArrayList<>();
        try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
            JsonNode root = objectMapper.readTree(in);
            catalogVersion = root.path("catalogVersion").asText("unset");
            for (JsonNode n : root.path("rules")) {
                loaded.add(new ContractIssueRule(
                        n.path("ruleId").asText(),
                        n.path("contractType").asText("GENERAL_CONTRACT"),
                        ContractIssueType.valueOf(n.path("issueType").asText()),
                        readStringList(n.path("requiredEvidence")),
                        readStringList(n.path("authorityArticleIds")),
                        readStringList(n.path("conclusionGuards")),
                        n.path("ruleVersion").asText("1"),
                        n.path("enabled").asBoolean(true)));
            }
        } catch (Exception e) {
            log.error("ContractIssueRuleCatalog classpath load failed: {}", e.getMessage());
            catalogVersion = "empty";
        }
        return loaded;
    }

    private void replace(List<ContractIssueRule> loaded, String version, String src) {
        rules = List.copyOf(loaded);
        catalogVersion = StringUtils.hasText(version) ? version : "unset";
        source = src;
        log.info("ContractIssueRuleCatalog loaded version={} rules={} source={}",
                catalogVersion, rules.size(), source);
    }

    public String catalogVersion() {
        return catalogVersion;
    }

    public String source() {
        return source;
    }

    public List<ContractIssueRule> match(ContractIssueProfile profile) {
        if (profile == null || profile.issueTypes() == null || profile.issueTypes().isEmpty()) {
            return List.of();
        }
        List<ContractIssueRule> hit = new ArrayList<>();
        for (ContractIssueRule rule : rules) {
            if (rule == null || !rule.enabled()) {
                continue;
            }
            if (!profile.issueTypes().contains(rule.issueType())) {
                continue;
            }
            if (StringUtils.hasText(rule.contractType())
                    && !"GENERAL_CONTRACT".equals(rule.contractType())
                    && !rule.contractType().equalsIgnoreCase(profile.contractType())) {
                continue;
            }
            hit.add(rule);
        }
        return hit;
    }

    public List<ContractIssueRule> all() {
        return rules;
    }

    private static List<String> readStringList(JsonNode node) {
        List<String> out = new ArrayList<>();
        if (node == null || !node.isArray()) {
            return out;
        }
        for (JsonNode n : node) {
            if (n != null && StringUtils.hasText(n.asText())) {
                out.add(n.asText());
            }
        }
        return out;
    }
}
