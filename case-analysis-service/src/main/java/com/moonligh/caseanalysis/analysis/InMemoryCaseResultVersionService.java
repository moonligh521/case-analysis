package com.moonligh.caseanalysis.analysis;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 进程内结果版本，供契约测试与尚未落库的发布通道使用。 */
public final class InMemoryCaseResultVersionService implements CaseResultVersionService {

    static final List<String> TAB_KEYS = List.of("judgment", "lawApply", "opinion", "evidence", "extend");
    static final Set<String> NO_DATA_TABS = Set.of("judgment", "lawApply");

    private final ConcurrentHashMap<String, PublishedCaseResult> publishedSnapshots = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, SessionStore> sessions = new ConcurrentHashMap<>();

    @Override
    public void savePublished(PublishedCaseResult result) {
        if (result == null || result.sessionId() == null || result.sessionId().isBlank()) {
            return;
        }
        publishedSnapshots.put(result.sessionId(), result);
    }

    @Override
    public Optional<PublishedCaseResult> findPublished(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(publishedSnapshots.get(sessionId));
    }

    @Override
    public int currentVersion(String sessionId) {
        return findPublishedVersion(sessionId)
                .map(ResultVersion::version)
                .orElseGet(() -> findPublished(sessionId).map(PublishedCaseResult::version).orElse(0));
    }

    @Override
    public ResultVersion create(String sessionId, String factRevision) {
        if (sessionId == null || sessionId.isBlank()) {
            return new ResultVersion("", 0, factRevision, ResultVersion.CANDIDATE);
        }
        synchronized (this) {
            SessionStore store = sessions.computeIfAbsent(sessionId, key -> new SessionStore());
            int next = store.seq + 1;
            store.seq = next;
            MutableVersion created = new MutableVersion();
            created.header = new ResultVersion(
                    sessionId,
                    next,
                    factRevision == null ? "" : factRevision,
                    ResultVersion.CANDIDATE);
            store.versions.put(next, created);
            return created.header;
        }
    }

    @Override
    public Optional<ResultVersion> findOpenCandidate(String sessionId, String factRevision) {
        if (sessionId == null || sessionId.isBlank()) {
            return Optional.empty();
        }
        synchronized (this) {
            SessionStore store = sessions.get(sessionId);
            if (store == null) {
                return Optional.empty();
            }
            ResultVersion found = null;
            for (MutableVersion current : store.versions.values()) {
                if (current == null || current.header == null) {
                    continue;
                }
                if (ResultVersion.CANDIDATE.equals(current.header.status())
                        && java.util.Objects.equals(current.header.sourceFactRevision(), factRevision)) {
                    found = current.header;
                }
            }
            return Optional.ofNullable(found);
        }
    }

    @Override
    public void markTabResult(String sessionId, int version, String tabCode, TabResult result) {
        if (sessionId == null || result == null || tabCode == null || tabCode.isBlank()) {
            return;
        }
        synchronized (this) {
            MutableVersion current = mutable(sessionId, version);
            if (current == null) {
                return;
            }
            SessionStore store = sessions.get(sessionId);
            if (store != null && store.repairingVersion != null && store.repairingVersion == version) {
                return;
            }
            String expectedRevision = current.header.sourceFactRevision();
            String incomingRevision = result.sourceFactRevision();
            if (incomingRevision != null && !incomingRevision.isBlank() && !incomingRevision.equals(expectedRevision)) {
                return;
            }
            if (ResultVersion.PUBLISHED.equals(current.header.status()) && !publishableTab(tabCode, result.status())) {
                return;
            }
            current.tabs.put(tabCode, result);
        }
    }

    @Override
    public PublishDecision evaluate(String sessionId, int version) {
        synchronized (this) {
            MutableVersion current = mutable(sessionId, version);
            if (current == null) {
                return PublishDecision.WAIT;
            }
            for (String key : TAB_KEYS) {
                TabResult tab = current.tabs.get(key);
                if (tab == null || tab.status() == null || tab.status().isBlank()
                        || TabResult.GENERATING.equals(tab.status())) {
                    return PublishDecision.WAIT;
                }
            }
            boolean blocked = false;
            boolean failed = false;
            for (String key : TAB_KEYS) {
                TabResult tab = current.tabs.get(key);
                if (TabResult.BLOCKED.equals(tab.status())) {
                    blocked = true;
                } else if (TabResult.FAILED.equals(tab.status())
                        || TabResult.FAILED_TECHNICAL.equals(tab.status())
                        || (TabResult.NO_DATA.equals(tab.status()) && !NO_DATA_TABS.contains(key))) {
                    failed = true;
                }
            }
            if (blocked) {
                current.header = new ResultVersion(
                        current.header.sessionId(),
                        current.header.version(),
                        current.header.sourceFactRevision(),
                        P11FailClosedPolicy.BLOCKED);
                return PublishDecision.BLOCKED;
            }
            if (failed) {
                return PublishDecision.KEEP_OLD;
            }
            return PublishDecision.PUBLISH;
        }
    }

    @Override
    public void publish(String sessionId, int version) {
        synchronized (this) {
            PublishDecision decision = evaluate(sessionId, version);
            if (decision != PublishDecision.PUBLISH) {
                return;
            }
            SessionStore store = sessions.get(sessionId);
            MutableVersion current = mutable(sessionId, version);
            if (store == null || current == null) {
                return;
            }
            if (store.publishedVersion != null && store.publishedVersion != version) {
                MutableVersion previous = store.versions.get(store.publishedVersion);
                if (previous != null) {
                    previous.header = new ResultVersion(
                            previous.header.sessionId(),
                            previous.header.version(),
                            previous.header.sourceFactRevision(),
                            ResultVersion.SUPERSEDED);
                }
            }
            current.header = new ResultVersion(
                    current.header.sessionId(),
                    current.header.version(),
                    current.header.sourceFactRevision(),
                    ResultVersion.PUBLISHED);
            store.publishedVersion = version;
        }
    }

    @Override
    public Optional<ResultVersion> findPublishedVersion(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return Optional.empty();
        }
        synchronized (this) {
            SessionStore store = sessions.get(sessionId);
            if (store == null || store.publishedVersion == null) {
                return Optional.empty();
            }
            MutableVersion current = store.versions.get(store.publishedVersion);
            return current == null ? Optional.empty() : Optional.of(current.header);
        }
    }

    @Override
    public Optional<ResultVersion> findVersion(String sessionId, int version) {
        synchronized (this) {
            MutableVersion current = mutable(sessionId, version);
            return current == null ? Optional.empty() : Optional.of(current.header);
        }
    }

    @Override
    public Optional<TabResult> tab(String sessionId, int version, String tabCode) {
        synchronized (this) {
            MutableVersion current = mutable(sessionId, version);
            if (current == null || tabCode == null) {
                return Optional.empty();
            }
            return Optional.ofNullable(current.tabs.get(tabCode));
        }
    }

    @Override
    public void lockForRepair(String sessionId, int version) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        synchronized (this) {
            SessionStore store = sessions.computeIfAbsent(sessionId, key -> new SessionStore());
            store.repairingVersion = version;
        }
    }

    @Override
    public void unlockRepair(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        synchronized (this) {
            SessionStore store = sessions.get(sessionId);
            if (store != null) {
                store.repairingVersion = null;
            }
        }
    }

    @Override
    public boolean isRepairing(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return false;
        }
        synchronized (this) {
            SessionStore store = sessions.get(sessionId);
            return store != null && store.repairingVersion != null;
        }
    }

    private MutableVersion mutable(String sessionId, int version) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        SessionStore store = sessions.get(sessionId);
        if (store == null) {
            return null;
        }
        return store.versions.get(version);
    }

    private static boolean publishableTab(String tabCode, String status) {
        if (TabResult.COMPLETED.equals(status)) {
            return true;
        }
        return TabResult.NO_DATA.equals(status) && NO_DATA_TABS.contains(tabCode);
    }

    private static final class SessionStore {
        private final Map<Integer, MutableVersion> versions = new LinkedHashMap<>();
        private Integer publishedVersion;
        private Integer repairingVersion;
        private int seq;
    }

    private static final class MutableVersion {
        private ResultVersion header;
        private final Map<String, TabResult> tabs = new LinkedHashMap<>();
    }
}
