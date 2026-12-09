package com.moonligh.caseanalysis.controller.rag;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.rag.LegalRagService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * RAG 联调入口（只读检索，不生成文书）。
 */
@RestController
@RequestMapping("/legal-ai/rag")
@RequiredArgsConstructor
public class LegalRagController {

    private final LegalRagService legalRagService;

    /**
     * 用案情试检索法条与案例。
     */
    @PostMapping("/search")
    public Map<String, Object> search(@RequestBody Map<String, String> body) {
        String caseText = body == null ? null : body.get("caseText");
        List<DocumentPanelItem> statutes = legalRagService.searchStatutes(caseText);
        List<DocumentPanelItem> cases = legalRagService.searchCases(caseText);
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("statutes", statutes);
        res.put("cases", cases);
        res.put("statuteCount", statutes.size());
        res.put("caseCount", cases.size());
        return res;
    }
}
