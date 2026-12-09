package com.moonligh.caseanalysis.service.caseanalysis.authority;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 运行时法源目录：优先已发布 DB 版本；空库时用 classpath 种子并尝试落库发布。
 */
@Slf4j
@Component
public class LegalAuthorityCatalog {

    public static final String RESOURCE = "caseanalysis/p04/authority-catalog.json";

    private final ObjectMapper objectMapper;
    private AuthorityCatalogStore store;

    private volatile String catalogVersion = "unset";
    private volatile String source = "none";
    private final Map<String, LegalAuthorityArticle> byId = new LinkedHashMap<>();

    public LegalAuthorityCatalog(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Autowired(required = false)
    public void setStore(AuthorityCatalogStore store) {
        this.store = store;
    }

    @PostConstruct
    public void load() {
        reload();
    }

    /** 发布后或运维触发：重新装载已发布版本。 */
    public synchronized void reload() {
        if (tryLoadFromDb()) {
            return;
        }
        List<LegalAuthorityArticle> classpath = loadClasspathArticles();
        String version = catalogVersion;
        replace(classpath, version, "classpath");
        if (store != null && !classpath.isEmpty() && !store.hasPublishedContent()) {
            // rules 由 ContractIssueRuleCatalog 协作 seed；此处仅文章
            store.seedPublishedRelease(version, classpath, List.of());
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
        List<LegalAuthorityArticle> articles = store.loadPublishedArticles(ver.get());
        if (articles.isEmpty()) {
            return false;
        }
        replace(articles, ver.get(), "db:" + ver.get());
        return true;
    }

    private List<LegalAuthorityArticle> loadClasspathArticles() {
        List<LegalAuthorityArticle> loaded = new ArrayList<>();
        try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
            JsonNode root = objectMapper.readTree(in);
            catalogVersion = root.path("catalogVersion").asText("unset");
            for (JsonNode n : root.path("articles")) {
                LegalAuthorityArticle a = new LegalAuthorityArticle(
                        n.path("articleId").asText(),
                        n.path("authorityId").asText(),
                        n.path("authorityName").asText(),
                        n.path("articleNo").asText(),
                        n.path("articleText").asText(),
                        n.path("citationText").asText(),
                        AuthorityLevel.valueOf(n.path("level").asText("A_PRIMARY")),
                        n.path("effectiveStatus").asText("CURRENT"),
                        n.path("versionHash").asText());
                if (StringUtils.hasText(a.articleId())) {
                    loaded.add(a);
                }
            }
        } catch (Exception e) {
            log.error("LegalAuthorityCatalog classpath load failed: {}", e.getMessage());
            catalogVersion = "empty";
        }
        return loaded;
    }

    private void replace(List<LegalAuthorityArticle> articles, String version, String src) {
        byId.clear();
        for (LegalAuthorityArticle a : articles) {
            if (a != null && StringUtils.hasText(a.articleId())) {
                byId.put(a.articleId(), a);
            }
        }
        catalogVersion = StringUtils.hasText(version) ? version : "unset";
        source = src;
        log.info("LegalAuthorityCatalog loaded version={} articles={} source={}",
                catalogVersion, byId.size(), source);
    }

    public String catalogVersion() {
        return catalogVersion;
    }

    public String source() {
        return source;
    }

    public LegalAuthorityArticle get(String articleId) {
        return byId.get(articleId);
    }

    public List<LegalAuthorityArticle> all() {
        return new ArrayList<>(byId.values());
    }
}
