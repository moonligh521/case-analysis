package com.moonligh.caseanalysis.controller.catalog;

import com.moonligh.caseanalysis.common.knowledge.court.CourtCatalog;
import com.moonligh.caseanalysis.common.knowledge.court.CourtEntry;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 法院目录模糊检索，供文书与案情输入框共用。 */
@RestController
@RequestMapping("/legal-ai/courts")
@RequiredArgsConstructor
public class CourtSearchController {

    private final ObjectProvider<CourtCatalog> courtCatalog;

    @PostMapping("/search")
    public Map<String, Object> search(@RequestBody(required = false) CourtSearchReq req) {
        Map<String, Object> body = new LinkedHashMap<>();
        CourtCatalog catalog = courtCatalog.getIfAvailable();
        if (catalog == null) {
            body.put("ok", false);
            body.put("message", "法院目录未启用");
            body.put("items", List.of());
            return body;
        }
        CourtSearchReq q = req == null ? new CourtSearchReq() : req;
        int limit = q.getLimit() == null ? 15 : q.getLimit();
        List<CourtEntry> hits = catalog.search(q.getKeyword(), q.getProvinceName(), q.getLevelCode(), limit);
        List<Map<String, Object>> items = new ArrayList<>();
        for (CourtEntry e : hits) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", e.id());
            m.put("officialName", e.officialName());
            m.put("levelCode", e.levelCode());
            m.put("provinceName", e.provinceName());
            items.add(m);
        }
        body.put("ok", true);
        body.put("count", items.size());
        body.put("items", items);
        return body;
    }

    @Data
    public static class CourtSearchReq {
        private String keyword;
        private String provinceName;
        private String levelCode;
        private Integer limit;
    }
}
