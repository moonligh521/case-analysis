package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFactSemanticType;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFactEvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.InformationState;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 字符串事实 ↔ 结构化 CaseFact 桥接。阶段二 MVP：从兼容文本生成主数据，保留 facts 投影。
 */
public final class CaseFactBridge {

    private static final Pattern MATERIAL_LOCATOR = Pattern.compile(
            "^\\[材料:([^\\]·]+?)(?:\\s*[·.]\\s*p\\.(\\d+))?\\]\\s*");
    private static final Pattern USER_PREFIX = Pattern.compile("^\\[用户陈述]\\s*");
    private static final Pattern AI_PREFIX = Pattern.compile("^\\[AI归纳，待核]\\s*");
    private static final Pattern FILE_PREFIX = Pattern.compile("^\\[文件]\\s*");

    private CaseFactBridge() {}

    /** Rehydrates accepted lawyer resolutions into the canonical P03 fact input. */
    public static void mergeLawyerConfirmedFacts(List<FactItem> ledger, CaseOrganizeSnapshot snapshot) {
        mergeLawyerConfirmedFacts(ledger, null, snapshot);
    }

    public static void mergeLawyerConfirmedFacts(
            List<FactItem> ledger, EvidenceSnapshot evidenceSnapshot, CaseOrganizeSnapshot snapshot) {
        if (snapshot == null || ledger == null) return;
        List<CaseFact> facts = new ArrayList<>(snapshot.getCaseFacts() == null ? List.of() : snapshot.getCaseFacts());
        for (FactItem item : ledger) {
            if (item == null || !isLawyerResolution(item)) {
                continue;
            }
            String text = factItemText(item);
            if (!StringUtils.hasText(text)) continue;
            List<String> keys = associationKeys(item, evidenceSnapshot);
            CaseFact row = facts.stream()
                    .filter(f -> f != null && intersects(keys, factAssociationKeys(f)))
                    .findFirst()
                    .orElseGet(() -> {
                        CaseFact created = new CaseFact();
                        created.setCaseFactId(item.getFactId());
                        facts.add(created);
                        return created;
                    });
            row.setProposition(text);
            boolean accepted = "ACCEPTED".equalsIgnoreCase(item.getResolution());
            row.setStatus(accepted ? "LAWYER_CONFIRMED" : "REJECTED");
            row.setInformationState(accepted ? InformationState.LAWYER_CONFIRMED : InformationState.MISSING);
            row.setSourceType("LAWYER");
            row.setSemanticType(CaseFactSemanticType.CASE_FACT.code());
            row.setEvidenceIds(new ArrayList<>(item.getEvidenceIds() == null ? List.of() : item.getEvidenceIds()));
            List<String> sourceIds = new ArrayList<>();
            if (StringUtils.hasText(item.getFactId())) sourceIds.add(item.getFactId());
            if (item.getEvidenceIds() != null) sourceIds.addAll(item.getEvidenceIds());
            row.setSourceMaterialFactIds(sourceIds.stream().filter(StringUtils::hasText).distinct().toList());
            row.setAssociationKeys(keys);
            row.setSourceRefs(List.of(new SourceRef(
                    null, null, null, null, item.getFactId(), text, null,
                    SourceRefType.LAWYER_CONFIRMATION, item.getFactId())));
        }
        snapshot.setCaseFacts(facts);
    }

    private static boolean isLawyerResolution(FactItem item) {
        return ("ACCEPTED".equalsIgnoreCase(item.getResolution())
                        && "VERIFIED".equalsIgnoreCase(item.getStatus()))
                || "REJECTED".equalsIgnoreCase(item.getResolution())
                || "REJECTED".equalsIgnoreCase(item.getStatus());
    }

    private static boolean isLawyerResolution(CaseFact fact) {
        return "LAWYER".equalsIgnoreCase(fact.getSourceType())
                && ("LAWYER_CONFIRMED".equalsIgnoreCase(fact.getStatus())
                        || "REJECTED".equalsIgnoreCase(fact.getStatus()));
    }

    private static List<String> associationKeys(FactItem item, EvidenceSnapshot evidenceSnapshot) {
        java.util.LinkedHashSet<String> keys = new java.util.LinkedHashSet<>();
        addSourceKey(keys, item.getFactId());
        List<String> anchors = new ArrayList<>();
        if (item.getEvidenceIds() != null) {
            for (String evidenceId : item.getEvidenceIds()) {
                addSourceKey(keys, evidenceId);
                if (StringUtils.hasText(evidenceId)) anchors.add(evidenceId);
            }
        }
        if (evidenceSnapshot != null && evidenceSnapshot.getEvidence() != null) {
            for (var evidence : evidenceSnapshot.getEvidence()) {
                if (evidence == null || item.getEvidenceIds() == null
                        || !item.getEvidenceIds().contains(evidence.getEvidenceId())) continue;
                for (String anchor : List.of(
                        value(evidence.getFactId()),
                        value(evidence.getAttachmentId()),
                        value(evidence.getLocator()))) {
                    if (StringUtils.hasText(anchor)) anchors.add(anchor);
                }
                addSourceKey(keys, evidence.getFactId());
                addSourceKey(keys, evidence.getFactId());
            }
        }
        for (String anchor : anchors) addNormalizedAnchorKey(keys, item.getNormalizedKey(), anchor);
        if (StringUtils.hasText(item.getStatement())) {
            Matcher locator = MATERIAL_LOCATOR.matcher(item.getStatement().trim());
            if (locator.find()) {
                String anchor = locator.group(1).trim()
                        + (StringUtils.hasText(locator.group(2)) ? ":p." + locator.group(2) : "");
                addNormalizedAnchorKey(keys, item.getNormalizedKey(), anchor);
                addNormalizedTextAnchorKey(keys, item.getStatement().substring(locator.end()), anchor);
            }
        }
        return List.copyOf(keys);
    }

    private static List<String> associationKeys(CaseMaterialFactSet.CaseMaterialFact fact) {
        java.util.LinkedHashSet<String> keys = new java.util.LinkedHashSet<>();
        addSourceKey(keys, fact.caseFactId());
        if (fact.evidenceRefs() != null) {
            for (CaseMaterialFactSet.EvidenceRef ref : fact.evidenceRefs()) {
                if (ref == null) continue;
                addSourceKey(keys, ref.factId());
                addNormalizedAnchorKey(keys, fact.normalizedKey(), ref.factId());
                addNormalizedAnchorKey(keys, fact.normalizedKey(), ref.attachmentId());
                addNormalizedAnchorKey(
                        keys, fact.normalizedKey(), ref.attachmentId() + ":p." + ref.pageFrom());
                String fileAnchor = ref.fileName()
                        + (ref.pageFrom() > 0 ? ":p." + ref.pageFrom() : "");
                addNormalizedAnchorKey(keys, fact.normalizedKey(), fileAnchor);
                addNormalizedTextAnchorKey(keys, ref.quote(), fileAnchor);
            }
        }
        return List.copyOf(keys);
    }

    private static List<String> factAssociationKeys(CaseFact fact) {
        java.util.LinkedHashSet<String> keys = new java.util.LinkedHashSet<>();
        if (fact.getAssociationKeys() != null) keys.addAll(fact.getAssociationKeys());
        if (fact.getSourceMaterialFactIds() != null) {
            fact.getSourceMaterialFactIds().forEach(id -> addSourceKey(keys, id));
        }
        if (fact.getEvidenceIds() != null) fact.getEvidenceIds().forEach(id -> addSourceKey(keys, id));
        if (fact.getSourceRefs() != null) {
            for (SourceRef ref : fact.getSourceRefs()) {
                if (ref == null) continue;
                addSourceKey(keys, ref.refId());
                addSourceKey(keys, ref.factId());
            }
        }
        return List.copyOf(keys);
    }

    private static boolean intersects(List<String> left, List<String> right) {
        if (left == null || right == null || left.isEmpty() || right.isEmpty()) return false;
        java.util.Set<String> values = new java.util.HashSet<>(left);
        return right.stream().anyMatch(values::contains);
    }

    private static void addSourceKey(java.util.Set<String> keys, String sourceId) {
        if (StringUtils.hasText(sourceId)) keys.add("SOURCE:" + normalizeAssociation(sourceId));
    }

    private static void addNormalizedAnchorKey(
            java.util.Set<String> keys, String normalizedKey, String anchor) {
        if (StringUtils.hasText(normalizedKey) && StringUtils.hasText(anchor)) {
            keys.add("NORM:" + normalizeAssociation(normalizedKey) + "|ANCHOR:" + normalizeAssociation(anchor));
        }
    }

    private static void addNormalizedTextAnchorKey(
            java.util.Set<String> keys, String text, String anchor) {
        if (StringUtils.hasText(text) && StringUtils.hasText(anchor)) {
            keys.add("TEXT:" + normalizeAssociation(text) + "|ANCHOR:" + normalizeAssociation(anchor));
        }
    }

    private static String normalizeAssociation(String value) {
        return value == null
                ? ""
                : value.toLowerCase(Locale.ROOT).replaceAll("[\\p{P}\\p{Z}\\s]+", "");
    }

    private static String value(String value) {
        return value == null ? "" : value;
    }

    private static String factItemText(FactItem item) {
        if (StringUtils.hasText(item.getStatement())) return item.getStatement().trim();
        return java.util.stream.Stream.of(
                        item.getSubject(), item.getPredicate(), item.getObjectValue(),
                        item.getValue(), item.getDate(), item.getContractClause())
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .collect(java.util.stream.Collectors.joining(" "));
    }

    /** Builds the canonical fact layer from the frozen input plus explicit post-freeze human/model rows. */
    public static List<CaseFact> fromFrozenInput(
            StandaloneInputPack pack, CaseOrganizeSnapshot snapshot, String factRevision) {
        if (pack == null) throw new IllegalArgumentException("standaloneInputPack required");
        Map<String, CaseFact> out = new LinkedHashMap<>();
        java.util.Set<String> conflicts = conflictIds(pack.conflicts());
        List<CaseFact> existing = snapshot == null || snapshot.getCaseFacts() == null
                ? List.of()
                : snapshot.getCaseFacts();
        List<CaseFact> resolutions = existing.stream()
                .filter(java.util.Objects::nonNull)
                .filter(CaseFactBridge::isLawyerResolution)
                .toList();
        java.util.Set<CaseFact> consumedResolutions =
                java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        int order = 0;
        for (CaseMaterialFactSet.CaseMaterialFact material : pack.materialFacts()) {
            if (material == null) continue;
            CaseMaterialFactSet.EvidenceRef anchor = material.evidenceRefs() == null
                    ? null
                    : material.evidenceRefs().stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);
            String text = materialText(material, anchor);
            if (!StringUtils.hasText(text)) continue;
            CaseFact fact = new CaseFact();
            fact.setProposition(text);
            fact.setSemanticType(CaseFactSemanticClassifier.classify(material).code());
            fact.setPayload(material.payload() == null
                    ? new LinkedHashMap<>() : new LinkedHashMap<>(material.payload()));
            fact.setSourceType("MATERIAL");
            List<String> materialKeys = associationKeys(material);
            CaseFact resolution = resolutions.stream()
                    .filter(candidate -> intersects(materialKeys, factAssociationKeys(candidate)))
                    .findFirst()
                    .orElse(null);
            fact.setInformationState(resolution != null
                    ? resolution.getInformationState()
                    : isConflicted(material, conflicts)
                    ? InformationState.CONTESTED
                    : hasDirectSegment(anchor)
                            ? InformationState.MATERIAL_PROVEN
                            : InformationState.INFERRED);
            fact.setStatus(resolution != null && "REJECTED".equalsIgnoreCase(resolution.getStatus())
                    ? "REJECTED"
                    : switch (fact.getInformationState()) {
                        case CONTESTED -> "CONFLICTING";
                        case MATERIAL_PROVEN -> "PROVEN";
                        case LAWYER_CONFIRMED -> "LAWYER_CONFIRMED";
                        default -> "INFERRED";
                    });
            if (resolution != null) {
                fact.setSourceType("LAWYER");
                consumedResolutions.add(resolution);
            }
            fact.setFactRevision(factRevision);
            fact.setDisplayOrder(++order);
            fact.setSourceMaterialFactIds(List.of(material.caseFactId()));
            fact.setAssociationKeys(materialKeys);
            List<SourceRef> refs = new ArrayList<>();
            if (material.evidenceRefs() != null) {
                for (CaseMaterialFactSet.EvidenceRef ref : material.evidenceRefs()) {
                    if (ref == null) continue;
                    refs.add(new SourceRef(
                            ref.attachmentId(), ref.fileName(), ref.pageFrom(), ref.pageTo(), ref.factId(),
                            ref.quote(), ref.confidence(), SourceRefType.MATERIAL_SEGMENT, ref.factId()));
                    fact.getEvidenceIds().add(ref.factId());
                }
            }
            if (resolution != null) {
                if (resolution.getEvidenceIds() != null) fact.getEvidenceIds().addAll(resolution.getEvidenceIds());
                if (resolution.getSourceRefs() != null) refs.addAll(resolution.getSourceRefs());
                fact.setAssociationKeys(java.util.stream.Stream.concat(
                                materialKeys.stream(), factAssociationKeys(resolution).stream())
                        .distinct().toList());
            }
            fact.setEvidenceIds(fact.getEvidenceIds().stream().filter(StringUtils::hasText).distinct().toList());
            fact.setSourceRefs(refs);
            String anchorKey = anchor == null
                    ? material.caseFactId()
                    : anchor.attachmentId() + ":" + anchor.pageFrom() + ":" + anchor.pageTo() + ":" + anchor.factId();
            fact.setCaseFactId(stableId(pack.sessionId(), factRevision, text, anchorKey));
            freezeCanonicalFields(fact, pack.sessionId(), factRevision);
            out.put(fact.getCaseFactId(), fact);
        }
        if (StringUtils.hasText(pack.summary())) {
            CaseFact user = canonicalFact(
                    pack.sessionId(), factRevision, pack.summary().trim(), "USER_ASSERTION",
                    InformationState.USER_STATED, "summary", ++order);
            out.putIfAbsent(user.getCaseFactId(), user);
        }
        for (CaseFact source : existing) {
            if (source == null || consumedResolutions.contains(source)
                    || !StringUtils.hasText(source.getProposition())) continue;
            InformationState state = explicitState(source);
            String anchor = StringUtils.hasText(source.getCaseFactId()) ? source.getCaseFactId() : source.getSourceType();
            CaseFact fact = canonicalFact(
                    pack.sessionId(), factRevision, source.getProposition().trim(), source.getSourceType(),
                    state, anchor, ++order);
            fact.setSemanticType(source.getSemanticType());
            fact.setPayload(new LinkedHashMap<>(
                    source.getPayload() == null ? Map.of() : source.getPayload()));
            fact.setOwner(source.getOwner());
            fact.setStatus(source.getStatus());
            fact.setEvidenceIds(new ArrayList<>(source.getEvidenceIds() == null ? List.of() : source.getEvidenceIds()));
            fact.setSourceMaterialFactIds(new ArrayList<>(
                    source.getSourceMaterialFactIds() == null ? List.of() : source.getSourceMaterialFactIds()));
            fact.setAssociationKeys(new ArrayList<>(factAssociationKeys(source)));
            if ("REJECTED".equalsIgnoreCase(source.getStatus())) fact.setInformationState(InformationState.MISSING);
            if (source.getSourceRefs() != null && !source.getSourceRefs().isEmpty()) {
                fact.setSourceRefs(new ArrayList<>(source.getSourceRefs()));
            }
            freezeCanonicalFields(fact, pack.sessionId(), factRevision);
            out.putIfAbsent(fact.getCaseFactId(), fact);
        }
        return List.copyOf(out.values());
    }

    private static CaseFact canonicalFact(
            String sessionId,
            String revision,
            String text,
            String sourceType,
            InformationState state,
            String anchor,
            int order) {
        CaseFact fact = new CaseFact();
        fact.setCaseFactId(stableId(sessionId, revision, text, anchor));
        fact.setProposition(text);
        fact.setSemanticType(CaseFactSemanticType.CASE_FACT.code());
        fact.setSourceType(sourceType);
        fact.setInformationState(state);
        fact.setStatus(switch (state) {
            case MATERIAL_PROVEN -> "PROVEN";
            case USER_STATED -> "CLAIMED";
            case LAWYER_CONFIRMED -> "LAWYER_CONFIRMED";
            case CONTESTED -> "CONFLICTING";
            case INFERRED -> "INFERRED";
            case MISSING -> "PENDING_VERIFY";
        });
        fact.setFactRevision(revision);
        fact.setDisplayOrder(order);
        SourceRefType type = switch (state) {
            case USER_STATED -> SourceRefType.USER_STATEMENT;
            case LAWYER_CONFIRMED -> SourceRefType.LAWYER_CONFIRMATION;
            default -> SourceRefType.UPSTREAM_OBJECT;
        };
        fact.setSourceRefs(List.of(new SourceRef(
                null, null, null, null, anchor, text, null, type, anchor)));
        freezeCanonicalFields(fact, sessionId, revision);
        return fact;
    }

    private static void freezeCanonicalFields(CaseFact fact, String sessionId, String revision) {
        fact.setSessionId(sessionId);
        fact.setFactId(fact.getCaseFactId());
        fact.setRevision(revision);
        fact.setSubject(payloadText(fact, "subject", "actor", "party"));
        if (!StringUtils.hasText(fact.getSubject())) {
            fact.setSubject(StringUtils.hasText(fact.getOwner()) ? fact.getOwner() : "CASE");
        }
        fact.setPredicate(payloadText(fact, "predicate", "eventType", "type"));
        if (!StringUtils.hasText(fact.getPredicate())) {
            fact.setPredicate(StringUtils.hasText(fact.getSemanticType())
                    ? fact.getSemanticType() : CaseFactSemanticType.CASE_FACT.code());
        }
        fact.setObject(payloadText(fact, "object", "objectValue", "description", "text", "value"));
        if (!StringUtils.hasText(fact.getObject())) fact.setObject(fact.getProposition());
        fact.setTime(payloadText(fact, "time", "date", "occurredAt"));
        fact.setUnit(payloadText(fact, "unit", "currency"));
        String amount = payloadText(fact, "amount", "value");
        if (!StringUtils.hasText(amount) && "AMOUNT".equals(fact.getPredicate())) {
            amount = fact.getObject();
        }
        if (!StringUtils.hasText(fact.getUnit()) && "AMOUNT".equals(fact.getPredicate())
                && StringUtils.hasText(fact.getObject())) {
            if (fact.getObject().contains("万元")) fact.setUnit("万元");
            else if (fact.getObject().contains("元")) fact.setUnit("元");
        }
        if (StringUtils.hasText(amount)) {
            try {
                fact.setAmount(new java.math.BigDecimal(amount.replaceAll("[^0-9.\\-]", "")));
            } catch (NumberFormatException ignored) {
                fact.setAmount(null);
            }
        }
        if (fact.getCreatedAt() == null) fact.setCreatedAt(java.time.Instant.now());
        if (!StringUtils.hasText(fact.getSessionId())
                || !StringUtils.hasText(fact.getFactId())
                || !StringUtils.hasText(fact.getSubject())
                || !StringUtils.hasText(fact.getPredicate())
                || !StringUtils.hasText(fact.getObject())
                || fact.getInformationState() == null
                || fact.getSourceRefs() == null
                || fact.getSourceRefs().isEmpty()) {
            throw new IllegalStateException("new canonical CaseFact is incomplete");
        }
    }

    private static String payloadText(CaseFact fact, String... keys) {
        if (fact.getPayload() == null) return null;
        for (String key : keys) {
            Object value = fact.getPayload().get(key);
            if (value != null && StringUtils.hasText(String.valueOf(value))) {
                return String.valueOf(value).trim();
            }
        }
        return null;
    }

    private static InformationState explicitState(CaseFact fact) {
        if (fact.getInformationState() != null) return fact.getInformationState();
        String status = fact.getStatus() == null ? "" : fact.getStatus().toUpperCase(Locale.ROOT);
        String source = fact.getSourceType() == null ? "" : fact.getSourceType().toUpperCase(Locale.ROOT);
        if ("REJECTED".equals(status)) return InformationState.MISSING;
        if ("CONFLICTING".equals(status) || "CONTESTED".equals(status)) return InformationState.CONTESTED;
        if ("LAWYER_CONFIRMED".equals(status) || "LAWYER".equals(source)) return InformationState.LAWYER_CONFIRMED;
        if ("USER_ASSERTION".equals(source) || "CLAIMED".equals(status)) return InformationState.USER_STATED;
        if ("PROVEN".equals(status) && "MATERIAL".equals(source)) return InformationState.MATERIAL_PROVEN;
        return InformationState.INFERRED;
    }

    private static java.util.Set<String> conflictIds(List<CaseMaterialFactSet.CaseMaterialConflict> conflicts) {
        java.util.Set<String> ids = new java.util.HashSet<>();
        if (conflicts != null) {
            for (CaseMaterialFactSet.CaseMaterialConflict conflict : conflicts) {
                if (conflict != null && conflict.factIds() != null) ids.addAll(conflict.factIds());
            }
        }
        return ids;
    }

    private static boolean isConflicted(
            CaseMaterialFactSet.CaseMaterialFact fact, java.util.Set<String> conflictIds) {
        if (conflictIds.contains(fact.caseFactId())) return true;
        return fact.evidenceRefs() != null
                && fact.evidenceRefs().stream().anyMatch(ref -> ref != null && conflictIds.contains(ref.factId()));
    }

    private static boolean hasDirectSegment(CaseMaterialFactSet.EvidenceRef anchor) {
        return anchor != null && anchor.pageFrom() > 0 && StringUtils.hasText(anchor.quote());
    }

    private static String materialText(
            CaseMaterialFactSet.CaseMaterialFact fact, CaseMaterialFactSet.EvidenceRef anchor) {
        if (anchor != null && StringUtils.hasText(anchor.quote())) return anchor.quote().trim();
        if (fact.payload() != null) {
            for (String key : List.of("description", "text", "value", "content")) {
                Object value = fact.payload().get(key);
                if (value != null && StringUtils.hasText(String.valueOf(value))) return String.valueOf(value).trim();
            }
            if (!fact.payload().isEmpty()) return fact.payload().toString();
        }
        return fact.normalizedKey();
    }

    private static String stableId(String sessionId, String revision, String text, String anchor) {
        String normalized = text == null
                ? ""
                : text.toLowerCase(Locale.ROOT).replaceAll("[\\p{P}\\p{Z}\\s]+", "");
        String seed = String.valueOf(sessionId) + "|" + String.valueOf(revision) + "|" + normalized + "|" + anchor;
        return "CF-" + UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8));
    }

    /** 若 caseFacts 为空则从 facts 迁移；已有结构化数据则不动。 */
    public static void ensureCaseFacts(CaseOrganizeSnapshot snap) {
        if (snap == null) {
            return;
        }
        if (snap.getCaseFacts() != null && !snap.getCaseFacts().isEmpty()) {
            return;
        }
        List<CaseFact> built = fromStringFacts(snap.getFacts());
        snap.setCaseFacts(built);
        // 兼容：若 facts 空但有 caseFacts，回填展示串
        if ((snap.getFacts() == null || snap.getFacts().isEmpty()) && !built.isEmpty()) {
            snap.setFacts(toCompatStrings(built));
        }
    }

    public static List<CaseFact> fromStringFacts(List<String> facts) {
        List<CaseFact> out = new ArrayList<>();
        if (facts == null) {
            return out;
        }
        int i = 0;
        for (String raw : facts) {
            if (!StringUtils.hasText(raw)) {
                continue;
            }
            i++;
            out.add(fromRaw("CF" + i, raw.trim()));
        }
        return out;
    }

    public static CaseFact fromRaw(String caseFactId, String raw) {
        CaseFact cf = new CaseFact();
        cf.setCaseFactId(StringUtils.hasText(caseFactId) ? caseFactId : "CF-" + UUID.randomUUID());
        cf.setSemanticType(CaseFactSemanticType.CASE_FACT.code());

        Matcher mat = MATERIAL_LOCATOR.matcher(raw);
        if (mat.find()) {
            String file = mat.group(1) == null ? null : mat.group(1).trim();
            Integer page = null;
            if (mat.group(2) != null && !mat.group(2).isBlank()) {
                try {
                    page = Integer.parseInt(mat.group(2));
                } catch (NumberFormatException ignored) {
                    page = null;
                }
            }
            String proposition = raw.substring(mat.end()).trim();
            cf.setProposition(proposition);
            cf.setSourceType("MATERIAL");
            cf.setStatus("PENDING_VERIFY");
            if (StringUtils.hasText(file)) {
                String locator = page == null ? file : file + ":p." + page;
                cf.setSourceLocator(locator);
                CaseFactEvidenceRef ref = new CaseFactEvidenceRef();
                ref.setEvidenceId("ER-" + cf.getCaseFactId());
                ref.setFileName(file);
                ref.setPageNo(page);
                ref.setRelation("SUPPORT");
                ref.setValidationStatus("PENDING_VERIFY");
                ref.setCreatedBy("SYSTEM");
                ref.setQuote(proposition.length() > 120 ? proposition.substring(0, 120) : proposition);
                cf.getEvidenceRefs().add(ref);
                cf.getEvidenceIds().add(ref.getEvidenceId());
            }
            return cf;
        }
        if (USER_PREFIX.matcher(raw).find()) {
            cf.setProposition(USER_PREFIX.matcher(raw).replaceFirst("").trim());
            cf.setSourceType("USER_ASSERTION");
            cf.setStatus("CLAIMED");
            return cf;
        }
        if (AI_PREFIX.matcher(raw).find()) {
            cf.setProposition(AI_PREFIX.matcher(raw).replaceFirst("").trim());
            cf.setSourceType("AI");
            cf.setStatus("PENDING_VERIFY");
            return cf;
        }
        if (FILE_PREFIX.matcher(raw).find()) {
            cf.setProposition(FILE_PREFIX.matcher(raw).replaceFirst("").trim());
            cf.setSourceType("MATERIAL");
            cf.setStatus("PENDING_VERIFY");
            cf.setSourceLocator("file");
            return cf;
        }
        cf.setProposition(raw);
        cf.setSourceType("ORGANIZE");
        cf.setStatus("INFERRED");
        return cf;
    }

    public static List<String> toCompatStrings(List<CaseFact> caseFacts) {
        List<String> out = new ArrayList<>();
        if (caseFacts == null) {
            return out;
        }
        for (CaseFact cf : caseFacts) {
            if (cf == null || !StringUtils.hasText(cf.getProposition())) {
                continue;
            }
            out.add(toCompatString(cf));
        }
        return out;
    }

    public static String toCompatString(CaseFact cf) {
        String body = cf.getProposition() == null ? "" : cf.getProposition();
        if ("USER_ASSERTION".equals(cf.getSourceType())) {
            return "[用户陈述] " + body;
        }
        if ("AI".equals(cf.getSourceType())) {
            return "[AI归纳，待核] " + body;
        }
        if ("MATERIAL".equals(cf.getSourceType()) && StringUtils.hasText(cf.getSourceLocator())) {
            String loc = cf.getSourceLocator();
            int p = loc.lastIndexOf(":p.");
            if (p > 0) {
                return "[材料:" + loc.substring(0, p) + " · p." + loc.substring(p + 3) + "] " + body;
            }
            if (!"file".equals(loc)) {
                return "[材料:" + loc + "] " + body;
            }
            return "[文件] " + body;
        }
        return body;
    }

    /** 图谱状态：仅 DIRECT_PROOF+VERIFIED 可 CONFIRMED。 */
    public static String graphStatus(CaseFact cf) {
        if (cf == null) {
            return "INFERRED";
        }
        if (cf.getEvidenceRefs() != null) {
            boolean proven = cf.getEvidenceRefs().stream().anyMatch(r ->
                    r != null
                            && "DIRECT_PROOF".equalsIgnoreCase(r.getRelation())
                            && "VERIFIED".equalsIgnoreCase(r.getValidationStatus()));
            if (proven) {
                return "PROVEN";
            }
        }
        if (StringUtils.hasText(cf.getStatus())) {
            return cf.getStatus();
        }
        return "INFERRED";
    }
}
