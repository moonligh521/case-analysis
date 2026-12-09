package com.moonligh.caseanalysis.service.p01p02;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.infra.docparse.LegalFieldType;
import com.moonligh.caseanalysis.infra.jdbc.JdbcJsonCodec;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

class JdbcMaterialConfirmationStoreTest {

    @Test
    void persistAndReloadCandidatesQualityAndAudit() {
        EmbeddedDatabase db = new EmbeddedDatabaseBuilder()
                .setType(EmbeddedDatabaseType.H2)
                .setName("p01p02;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH")
                .build();
        try {
            JdbcTemplate jdbc = new JdbcTemplate(db);
            jdbc.execute("""
                    CREATE TABLE legal_material_page_quality (
                      attachment_id VARCHAR(64) NOT NULL,
                      page_no INT NOT NULL,
                      usability VARCHAR(32) NOT NULL,
                      readability_score DECIMAL(6,4) NULL,
                      ocr_confidence DECIMAL(6,4) NULL,
                      quality_flags_json CLOB NULL,
                      text_block_count INT NULL,
                      review_priority VARCHAR(8) NULL,
                      source_hash VARCHAR(32) NULL,
                      create_dt TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                      update_dt TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                      PRIMARY KEY (attachment_id, page_no)
                    )
                    """);
            jdbc.execute("""
                    CREATE TABLE legal_material_field_candidate (
                      candidate_id VARCHAR(64) NOT NULL,
                      case_id VARCHAR(64) NULL,
                      attachment_id VARCHAR(64) NOT NULL,
                      file_name VARCHAR(512) NULL,
                      page_no INT NOT NULL,
                      block_id VARCHAR(64) NULL,
                      field_type VARCHAR(64) NOT NULL,
                      raw_value CLOB NULL,
                      normalized_value CLOB NULL,
                      ai_original_value CLOB NULL,
                      confidence DECIMAL(6,4) NULL,
                      candidate_status VARCHAR(32) NOT NULL,
                      quote CLOB NULL,
                      bbox_json CLOB NULL,
                      risk_tags_json CLOB NULL,
                      version INT NOT NULL DEFAULT 1,
                      review_priority VARCHAR(8) NULL,
                      absence_reason VARCHAR(32) NULL,
                      create_dt TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                      update_dt TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                      PRIMARY KEY (candidate_id)
                    )
                    """);
            jdbc.execute("""
                    CREATE TABLE legal_material_confirmation_audit (
                      audit_id VARCHAR(64) NOT NULL,
                      attachment_id VARCHAR(64) NOT NULL,
                      material_version VARCHAR(256) NULL,
                      candidate_id VARCHAR(64) NULL,
                      operator_id VARCHAR(64) NULL,
                      action VARCHAR(64) NOT NULL,
                      original_value CLOB NULL,
                      corrected_value CLOB NULL,
                      reason VARCHAR(512) NULL,
                      version INT NULL,
                      operated_at TIMESTAMP NOT NULL,
                      PRIMARY KEY (audit_id)
                    )
                    """);
            MaterialConfirmationStore store = new JdbcMaterialConfirmationStore(jdbc, new JdbcJsonCodec(new ObjectMapper()));
            MaterialConfirmationService first = new MaterialConfirmationService(store);
            MaterialFieldCandidate amount = new MaterialFieldCandidate();
            amount.setCandidateId("c-jdbc");
            amount.setFieldType(LegalFieldType.AMOUNT);
            amount.setRawValue("1280000");
            amount.setNormalizedValue("1280000");
            amount.setFileName("采购合同.pdf");
            amount.setPageNo(1);
            amount.setQuote("合同总价1280000");
            amount.setReviewPriority("P0");
            amount.setCandidateStatus(FieldCandidateStatus.CANDIDATE);
            first.replaceCandidates("att-jdbc", List.of(amount));
            first.replacePageQualities("att-jdbc", List.of(MaterialPageQuality.of(
                    "att-jdbc", 1, PageUsability.READABLE, 0.91, 0.9, List.of("OK"), 2, "NONE", "h1")));
            first.confirmFile("att-jdbc", "v1", FileRelevance.RELATED, "lawyer", "确认稿");

            MaterialConfirmationService reloaded = new MaterialConfirmationService(store);
            assertEquals(1, reloaded.candidates("att-jdbc").size());
            assertEquals(FieldCandidateStatus.FIELD_CONFIRMED, reloaded.candidates("att-jdbc").get(0).getCandidateStatus());
            assertEquals(1, reloaded.pageQualities("att-jdbc").size());
            assertTrue(reloaded.audits("att-jdbc").stream().anyMatch(a -> "FILE_CONFIRM".equals(a.action())));
            assertEquals(FileConfirmStatus.FILE_CONFIRMED, reloaded.snapshot("att-jdbc", "v1").fileStatus());
        } finally {
            db.shutdown();
        }
    }
}
