package com.moonligh.caseanalysis.infra.docparse;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @RequiredArgsConstructor
public class MaterialUserRevisionService {
    private static final long CURRENT_CACHE_TTL_MS = 30_000L;

    private final JdbcTemplate jdbc;
    private final ConcurrentHashMap<String, CachedCurrent> currentCache = new ConcurrentHashMap<>();

    private record CachedCurrent(Optional<MaterialUserRevision> value, long atMs) {}

    @Transactional
    public MaterialUserRevision save(String attachmentId,String text,String reviewerId,String pipelineVersion){
        return save(attachmentId, text, reviewerId, pipelineVersion, null);
    }

    @Transactional
    public MaterialUserRevision save(
            String attachmentId,String text,String reviewerId,String pipelineVersion,String actionId){
        if(attachmentId==null||attachmentId.isBlank())throw new IllegalArgumentException("附件不能为空");
        if(text==null||text.isBlank())throw new IllegalArgumentException("确认稿不能为空");
        List<String> locked=jdbc.query("SELECT attachment_id FROM legal_material_attachment WHERE attachment_id=? FOR UPDATE",(rs,n)->rs.getString(1),attachmentId);
        if(locked.isEmpty())throw new IllegalArgumentException("附件不存在："+attachmentId);
        if (actionId != null && !actionId.isBlank()) {
            List<MaterialUserRevision> replay = jdbc.query(
                    "SELECT * FROM legal_material_user_revision WHERE attachment_id=? AND action_id=?",
                    (rs,n)->MaterialUserRevision.builder().revisionId(rs.getString("revision_id"))
                            .attachmentId(rs.getString("attachment_id")).revisionNo(rs.getInt("revision_no"))
                            .confirmedText(rs.getString("confirmed_text")).reviewerId(rs.getString("reviewer_id"))
                            .sourcePipelineVersion(rs.getString("source_pipeline_version"))
                            .current(rs.getBoolean("current_flag"))
                            .createdAt(rs.getTimestamp("create_dt").toLocalDateTime()).build(),
                    attachmentId, actionId);
            if (!replay.isEmpty()) return replay.get(0);
        }
        Integer max=jdbc.queryForObject("SELECT COALESCE(MAX(revision_no),0) FROM legal_material_user_revision WHERE attachment_id=?",Integer.class,attachmentId);
        int next=(max==null?0:max)+1;String id=UUID.randomUUID().toString().replace("-","");LocalDateTime now=LocalDateTime.now();
        jdbc.update("UPDATE legal_material_user_revision SET current_flag=0 WHERE attachment_id=? AND current_flag=1",attachmentId);
        jdbc.update("INSERT INTO legal_material_user_revision(revision_id,attachment_id,revision_no,confirmed_text,reviewer_id,source_pipeline_version,current_flag,create_dt,action_id) VALUES(?,?,?,?,?,?,1,?,?)",
                id,attachmentId,next,text,reviewerId,pipelineVersion,now,actionId);
        MaterialUserRevision saved = MaterialUserRevision.builder().revisionId(id).attachmentId(attachmentId).revisionNo(next)
                .confirmedText(text).reviewerId(reviewerId).sourcePipelineVersion(pipelineVersion).current(true).createdAt(now).build();
        currentCache.put(attachmentId, new CachedCurrent(Optional.of(saved), System.currentTimeMillis()));
        return saved;
    }

    public List<MaterialUserRevision> list(String attachmentId){return jdbc.query("SELECT * FROM legal_material_user_revision WHERE attachment_id=? ORDER BY revision_no DESC",(rs,n)->MaterialUserRevision.builder()
            .revisionId(rs.getString("revision_id")).attachmentId(rs.getString("attachment_id")).revisionNo(rs.getInt("revision_no"))
            .confirmedText(rs.getString("confirmed_text")).reviewerId(rs.getString("reviewer_id"))
            .sourcePipelineVersion(rs.getString("source_pipeline_version")).current(rs.getBoolean("current_flag"))
            .createdAt(rs.getTimestamp("create_dt").toLocalDateTime()).build(),attachmentId);}

    public Optional<MaterialUserRevision> current(String attachmentId){
        if(attachmentId==null||attachmentId.isBlank())return Optional.empty();
        CachedCurrent cached = currentCache.get(attachmentId);
        long now = System.currentTimeMillis();
        if (cached != null && now - cached.atMs() < CURRENT_CACHE_TTL_MS) {
            return cached.value();
        }
        List<MaterialUserRevision> rows=jdbc.query("SELECT * FROM legal_material_user_revision WHERE attachment_id=? AND current_flag=1 ORDER BY revision_no DESC LIMIT 1",(rs,n)->MaterialUserRevision.builder()
                .revisionId(rs.getString("revision_id")).attachmentId(rs.getString("attachment_id")).revisionNo(rs.getInt("revision_no"))
                .confirmedText(rs.getString("confirmed_text")).reviewerId(rs.getString("reviewer_id"))
                .sourcePipelineVersion(rs.getString("source_pipeline_version")).current(true)
                .createdAt(rs.getTimestamp("create_dt").toLocalDateTime()).build(),attachmentId);
        Optional<MaterialUserRevision> loaded = rows.stream().findFirst();
        currentCache.put(attachmentId, new CachedCurrent(loaded, now));
        return loaded;
    }

    public void invalidateCurrent(String attachmentId) {
        if (attachmentId != null) {
            currentCache.remove(attachmentId);
        }
    }
}
