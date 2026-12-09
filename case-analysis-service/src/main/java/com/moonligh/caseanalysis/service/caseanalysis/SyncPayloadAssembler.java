package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentCriticalSnippet;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentPageIndexLine;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSyncProperties;
import com.moonligh.caseanalysis.material.MaterialSnippetSupport;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 按预算把案情概要与附件包组装为 P02 用户载荷。
 */
@Component
public class SyncPayloadAssembler {

    private static final Logger log = LoggerFactory.getLogger(SyncPayloadAssembler.class);

    /** FAILED 包在总预算不足时仅保留文件名行的大致额度 */
    private static final int FAILED_NAME_ONLY_CHARS = 40;

    /** 同步预算配置 */
    private final CaseAnalysisSyncProperties props;

    /** 注入同步预算配置 */
    public SyncPayloadAssembler(CaseAnalysisSyncProperties props) {
        this.props = props;
    }

    /**
     * 组装 P02 用户侧载荷：头部 + 预算内附件包（packs 优先于原文）。
     */
    public String assemble(SyncRunReq req) {
        StringBuilder out = new StringBuilder();
        appendHeader(out, req);
        List<AttachmentSyncPack> packs = resolvePacks(req);
        if (packs.isEmpty()) {
            return out.toString();
        }
        requireConfirmedMaterialRevisions(packs);
        int remainBudget = Math.max(0, props.getUserBudgetChars() - out.length());
        int[] quotas = allocateQuotas(packs, remainBudget);
        out.append("附件摘录：\n");
        for (int i = 0; i < packs.size(); i++) {
            out.append(serializePack(packs.get(i), quotas[i]));
        }
        return out.toString();
    }

    /**
     * 写入案情概要 / 分析重点 / 法院 / 法官；概要超预留则截断并告警。
     */
    private void appendHeader(StringBuilder out, SyncRunReq req) {
        String summary = nullToEmpty(req.getSummary());
        int reserve = Math.max(0, props.getSummaryReserveChars());
        if (summary.length() > reserve) {
            int before = summary.length();
            summary = MaterialSnippetSupport.summarizePreferCritical(summary, reserve);
            warnTruncate("summary", before, summary.length());
        }
        out.append("案情概要：").append(summary).append('\n');
        out.append("分析重点：").append(nullToEmpty(req.getAnalysisFocus())).append('\n');
        out.append("我方角色：").append(nullToEmpty(req.getOurRole())).append('\n');
        out.append("分析目标：").append(nullToEmpty(req.getGoal())).append('\n');
        out.append("承办法院：").append(nullToEmpty(req.getCourt())).append('\n');
        out.append("承办法官：").append(nullToEmpty(req.getJudge())).append('\n');
    }

    /**
     * 非空 packs 直接用；否则按开关把 attachmentTexts 转成 pack；关闭开关则只出头部。
     */
    private List<AttachmentSyncPack> resolvePacks(SyncRunReq req) {
        List<AttachmentSyncPack> requested = req.getAttachmentPacks();
        if (requested != null) {
            List<AttachmentSyncPack> packs = new ArrayList<>();
            for (AttachmentSyncPack pack : requested) {
                if (pack != null) {
                    packs.add(pack);
                }
            }
            if (!packs.isEmpty()) {
                return packs;
            }
        }
        List<String> texts = req.getAttachmentTexts();
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        if (!props.isAllowRawAttachmentTexts()) {
            log.warn("sync payload ignored raw attachmentTexts; allow-raw-attachment-texts=false");
            return List.of();
        }
        throw new IllegalArgumentException("不再支持 attachmentTexts 旧材料入口；请先上传、确认并完成页段事实提取");
    }

    private void requireConfirmedMaterialRevisions(List<AttachmentSyncPack> packs) {
        if (props == null || !props.isMaterialSpiEnabled()) {
            return;
        }
        for (AttachmentSyncPack pack : packs) {
            if (pack != null && !StringUtils.hasText(pack.getOcrArtifactRevision())) {
                throw new IllegalArgumentException("P02 只接受已确认的 MaterialArtifact revision："
                        + (StringUtils.hasText(pack.getFileName()) ? pack.getFileName() : pack.getAttachmentId()));
            }
        }
    }

    /**
     * 先给每包预留 perPackMinChars；不足时 FAILED 只留文件名；剩余按质量与密度加权。
     */
    private int[] allocateQuotas(List<AttachmentSyncPack> packs, int budget) {
        int n = packs.size();
        int[] quotas = new int[n];
        if (n == 0 || budget <= 0) {
            return quotas;
        }
        int minPer = Math.max(0, props.getPerPackMinChars());
        long needMin = (long) n * minPer;
        if (needMin <= budget) {
            int leftover = budget - n * minPer;
            int[] weights = new int[n];
            int weightSum = 0;
            for (int i = 0; i < n; i++) {
                weights[i] = packWeight(packs.get(i));
                weightSum += weights[i];
            }
            int givenExtra = 0;
            for (int i = 0; i < n; i++) {
                int extra = weightSum == 0 ? leftover / n : (int) ((long) leftover * weights[i] / weightSum);
                quotas[i] = minPer + extra;
                givenExtra += extra;
            }
            quotas[n - 1] += leftover - givenExtra;
            return quotas;
        }
        return allocateTightBudget(packs, budget);
    }

    /**
     * 总预算不够每包最低额度：FAILED 只留文件名行，其余均分剩余。
     */
    private int[] allocateTightBudget(List<AttachmentSyncPack> packs, int budget) {
        int n = packs.size();
        int[] quotas = new int[n];
        int failedCount = 0;
        for (AttachmentSyncPack pack : packs) {
            if (isFailed(pack)) {
                failedCount++;
            }
        }
        int failedBudget = Math.min(budget, failedCount * FAILED_NAME_ONLY_CHARS);
        int remain = budget - failedBudget;
        int active = n - failedCount;
        int perActive = active == 0 ? 0 : remain / active;
        int leftover = active == 0 ? 0 : remain % active;
        int failedLeft = failedBudget;
        for (int i = 0; i < n; i++) {
            if (isFailed(packs.get(i))) {
                quotas[i] = Math.min(FAILED_NAME_ONLY_CHARS, failedLeft);
                failedLeft -= quotas[i];
            } else {
                quotas[i] = perActive;
            }
        }
        for (int i = n - 1; i >= 0 && leftover > 0; i--) {
            if (!isFailed(packs.get(i))) {
                quotas[i] += leftover;
                leftover = 0;
            }
        }
        return quotas;
    }

    /**
     * OK 权重大于 DEGRADED；同级叠加片段数与正文密度。
     */
    private int packWeight(AttachmentSyncPack pack) {
        int weight = 1;
        String quality = pack.getQuality();
        if ("OK".equalsIgnoreCase(quality)) {
            weight += 2;
        } else if ("DEGRADED".equalsIgnoreCase(quality)) {
            weight += 1;
        }
        List<AttachmentCriticalSnippet> snippets = pack.getCriticalSnippets();
        if (snippets != null) {
            weight += snippets.size();
        }
        String body = pack.getBody();
        if (body != null) {
            weight += Math.min(8, body.length() / 500);
        }
        return Math.max(1, weight);
    }

    /**
     * 序列化单包：标题 → 关键片段（优先占比例额度）→ 截断正文 → 压缩页索引。
     */
    private String serializePack(AttachmentSyncPack pack, int quota) {
        String fileName = StringUtils.hasText(pack.getFileName()) ? pack.getFileName().trim() : "附件";
        String source = pack.getSource() == null ? "" : pack.getSource();
        String quality = pack.getQuality() == null ? "" : pack.getQuality();
        String title = "【" + fileName + "】[" + source + "/" + quality + "]";
        if (quota <= 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(title).append('\n');
        if (isFailed(pack) && quota <= FAILED_NAME_ONLY_CHARS) {
            return sb.toString();
        }
        int remain = Math.max(0, quota - sb.length());
        appendCritical(sb, pack, remain, quota);
        remain = Math.max(0, quota - sb.length());
        appendBody(sb, pack, remain);
        remain = Math.max(0, quota - sb.length());
        appendPageIndex(sb, pack, remain);
        return sb.toString();
    }

    /**
     * 关键片段优先占 criticalReserveRatio * 包额度，超出则截断并告警。
     */
    private void appendCritical(StringBuilder sb, AttachmentSyncPack pack, int remain, int quota) {
        List<AttachmentCriticalSnippet> snippets = pack.getCriticalSnippets();
        if (snippets == null || snippets.isEmpty() || remain <= 0) {
            return;
        }
        int criticalBudget = Math.min(remain, (int) Math.floor(quota * props.getCriticalReserveRatio()));
        if (criticalBudget <= 0) {
            return;
        }
        List<AttachmentCriticalSnippet> eligible = new ArrayList<>();
        for (AttachmentCriticalSnippet snip : snippets) {
            if (snip != null && StringUtils.hasText(snip.getText())) {
                eligible.add(snip);
            }
        }
        if (eligible.isEmpty()) {
            return;
        }
        StringBuilder crit = new StringBuilder();
        for (int i = 0; i < eligible.size(); i++) {
            AttachmentCriticalSnippet snip = eligible.get(i);
            String type = StringUtils.hasText(snip.getType()) ? snip.getType() : "OTHER";
            String line = "- [" + type + "] " + snip.getText().trim() + formatSourceSuffix(snip) + "\n";
            if (crit.length() + line.length() <= criticalBudget) {
                crit.append(line);
                continue;
            }
            int room = criticalBudget - crit.length();
            if (room > 8) {
                int before = line.length();
                crit.append(line, 0, room - 1).append('…').append('\n');
                warnTruncate(pack.getAttachmentId(), before, room);
            }
            int dropped = eligible.size() - i - 1;
            if (dropped > 0) {
                warnDroppedCriticals(pack.getAttachmentId(), dropped, i);
            }
            break;
        }
        sb.append(crit);
    }

    /**
     * 正文按剩余额度截断，优先保留关键命中窗口。
     */
    private void appendBody(StringBuilder sb, AttachmentSyncPack pack, int remain) {
        String body = pack.getBody() == null ? "" : pack.getBody();
        if (!StringUtils.hasText(body) || remain <= 0) {
            return;
        }
        int before = body.length();
        String clipped = MaterialSnippetSupport.summarizePreferCritical(body, remain);
        if (clipped.length() < before) {
            warnTruncate(pack.getAttachmentId(), before, clipped.length());
        }
        sb.append(clipped);
        if (!clipped.endsWith("\n")) {
            sb.append('\n');
        }
    }

    /**
     * 有剩余额度时追加压缩页索引；放不下则告警截断。
     */
    private void appendPageIndex(StringBuilder sb, AttachmentSyncPack pack, int remain) {
        List<AttachmentPageIndexLine> index = pack.getPageIndex();
        if (index == null || index.isEmpty() || remain <= 4) {
            return;
        }
        StringBuilder idx = new StringBuilder("页索引：");
        boolean first = true;
        int before = 0;
        for (AttachmentPageIndexLine line : index) {
            if (line == null) {
                continue;
            }
            String bit = (first ? "" : "；") + "p" + line.getPage() + ":" + nullToEmpty(line.getLine());
            before += bit.length();
            if (idx.length() + bit.length() > remain) {
                warnTruncate(pack.getAttachmentId(), before, idx.length());
                break;
            }
            idx.append(bit);
            first = false;
        }
        if (idx.length() <= "页索引：".length()) {
            return;
        }
        sb.append(idx).append('\n');
    }

    private boolean isFailed(AttachmentSyncPack pack) {
        return pack != null && "FAILED".equalsIgnoreCase(pack.getQuality());
    }

    private void warnTruncate(String attachmentId, int before, int after) {
        log.warn("sync payload truncate attachmentId={} before={} after={}", attachmentId, before, after);
    }

    private void warnDroppedCriticals(String attachmentId, int dropped, int afterIndex) {
        log.warn(
                "sync payload dropped critical snippets attachmentId={} dropped={} afterIndex={}",
                attachmentId,
                dropped,
                afterIndex);
    }

    private static String formatSourceSuffix(AttachmentCriticalSnippet snip) {
        if (snip == null || snip.getSource() == null) {
            return "";
        }
        var src = snip.getSource();
        StringBuilder loc = new StringBuilder();
        if (src.getPageNo() != null) {
            loc.append('p').append(src.getPageNo());
        }
        if (StringUtils.hasText(src.getElementId())) {
            if (loc.length() > 0) {
                loc.append('·');
            }
            loc.append(src.getElementId().trim());
        } else if (StringUtils.hasText(src.getChunkId())) {
            if (loc.length() > 0) {
                loc.append('·');
            }
            loc.append(src.getChunkId().trim());
        }
        if (loc.length() == 0) {
            return "";
        }
        String type = StringUtils.hasText(src.getEvidenceType()) ? src.getEvidenceType() : "SRC";
        return " ⟨" + type + "·" + loc + "⟩";
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
