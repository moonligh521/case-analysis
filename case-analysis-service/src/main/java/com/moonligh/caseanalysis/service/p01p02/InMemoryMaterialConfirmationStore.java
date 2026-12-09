package com.moonligh.caseanalysis.service.p01p02;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.util.StringUtils;

public class InMemoryMaterialConfirmationStore implements MaterialConfirmationStore {

    private final ConcurrentHashMap<String, List<MaterialFieldCandidate>> candidates = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, List<MaterialPageQuality>> qualities = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, List<MaterialConfirmationAudit>> audits = new ConcurrentHashMap<>();

    @Override
    public void saveCandidates(String attachmentId, List<MaterialFieldCandidate> next) {
        if (!StringUtils.hasText(attachmentId)) {
            return;
        }
        List<MaterialFieldCandidate> copy = new ArrayList<>();
        if (next != null) {
            for (MaterialFieldCandidate c : next) {
                if (c != null) {
                    copy.add(c.copy());
                }
            }
        }
        candidates.put(attachmentId, copy);
    }

    @Override
    public List<MaterialFieldCandidate> loadCandidates(String attachmentId) {
        List<MaterialFieldCandidate> src = candidates.get(attachmentId);
        if (src == null) {
            return List.of();
        }
        List<MaterialFieldCandidate> out = new ArrayList<>();
        for (MaterialFieldCandidate c : src) {
            out.add(c.copy());
        }
        return out;
    }

    @Override
    public void savePageQualities(String attachmentId, List<MaterialPageQuality> next) {
        if (!StringUtils.hasText(attachmentId)) {
            return;
        }
        qualities.put(attachmentId, next == null ? List.of() : List.copyOf(next));
    }

    @Override
    public List<MaterialPageQuality> loadPageQualities(String attachmentId) {
        return qualities.getOrDefault(attachmentId, List.of());
    }

    @Override
    public void appendAudit(MaterialConfirmationAudit audit) {
        if (audit == null || !StringUtils.hasText(audit.attachmentId())) {
            return;
        }
        audits.computeIfAbsent(audit.attachmentId(), k -> new ArrayList<>()).add(audit);
    }

    @Override
    public List<MaterialConfirmationAudit> loadAudits(String attachmentId) {
        return List.copyOf(audits.getOrDefault(attachmentId, List.of()));
    }
}
