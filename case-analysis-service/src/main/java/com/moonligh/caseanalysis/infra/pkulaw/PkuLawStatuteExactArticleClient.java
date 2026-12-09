package com.moonligh.caseanalysis.infra.pkulaw;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.rag.StatuteArticleLookup.StatuteHit;
import com.moonligh.caseanalysis.infra.rag.StatuteExactArticleClient;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * MCP get_article 精确取条，供必选法条 merge。
 */
@Component
@RequiredArgsConstructor
public class PkuLawStatuteExactArticleClient implements StatuteExactArticleClient {

    private final PkuLawStatuteSearchService statuteSearchService;

    @Override
    public Optional<StatuteHit> findExact(String lawName, String articleNo) {
        return statuteSearchService.findExactArticle(lawName, articleNo)
                .filter(item -> item != null && StringUtils.hasText(item.getContent()))
                .map(PkuLawStatuteExactArticleClient::toHit);
    }

    private static StatuteHit toHit(DocumentPanelItem item) {
        String law = StringUtils.hasText(item.getName()) ? item.getName() : "";
        String art = item.getArticleNo();
        return new StatuteHit(item.getChunkId(), law, art, item.getContent().trim());
    }
}
