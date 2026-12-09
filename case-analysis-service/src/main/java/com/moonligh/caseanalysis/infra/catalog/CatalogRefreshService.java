package com.moonligh.caseanalysis.infra.catalog;

import com.moonligh.caseanalysis.common.knowledge.court.CourtCatalog;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisModelCatalog;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptCatalog;
import com.moonligh.caseanalysis.infra.causecatalog.CaseCauseCatalog;
import com.moonligh.caseanalysis.infra.dashscope.DashScopeCredentialCatalog;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawAccountAuthResolver;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * 运营配置缓存按需刷新：启动时各 Catalog 已加载一次；改库后调用本服务拉最新，不再定时轮询。
 */
@Log4j2
@Service
@RequiredArgsConstructor
public class CatalogRefreshService {

    private final CaseAnalysisPromptCatalog promptCatalog;
    private final CaseAnalysisModelCatalog modelCatalog;
    private final DashScopeCredentialCatalog credentialCatalog;
    private final ObjectProvider<CaseCauseCatalog> causeCatalog;
    private final ObjectProvider<CourtCatalog> courtCatalog;
    private final ObjectProvider<PkuLawAccountAuthResolver> pkuAuthResolver;

    /**
     * 刷新 Prompt / 模型 / 凭证 / 案由 / 法宝账号等内存缓存。
     *
     * @return 各组件刷新结果（ok / skipped / error）
     */
    public Map<String, Object> refreshAll() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("promptCatalog", run("promptCatalog", promptCatalog::refresh));
        out.put("modelCatalog", run("modelCatalog", modelCatalog::refresh));
        out.put("dashscopeCredential", run("dashscopeCredential", credentialCatalog::refresh));
        CaseCauseCatalog causes = causeCatalog.getIfAvailable();
        out.put(
                "caseCauseCatalog",
                causes == null ? Map.of("ok", true, "skipped", true) : run("caseCauseCatalog", causes::refresh));
        CourtCatalog courts = courtCatalog.getIfAvailable();
        out.put(
                "courtCatalog",
                courts == null ? Map.of("ok", true, "skipped", true) : run("courtCatalog", courts::refresh));
        PkuLawAccountAuthResolver auth = pkuAuthResolver.getIfAvailable();
        out.put(
                "pkuLawAccountAuth",
                auth == null ? Map.of("ok", true, "skipped", true) : run("pkuLawAccountAuth", auth::refresh));
        log.info("运营配置缓存已按需刷新：{}", out.keySet());
        return out;
    }

    private static Map<String, Object> run(String name, Runnable action) {
        Map<String, Object> m = new LinkedHashMap<>();
        try {
            action.run();
            m.put("ok", true);
        } catch (Exception e) {
            m.put("ok", false);
            m.put("error", e.getMessage());
        }
        return m;
    }
}
