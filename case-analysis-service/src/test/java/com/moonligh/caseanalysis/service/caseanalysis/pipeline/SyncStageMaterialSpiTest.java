package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.service.attachment.AttachmentService;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSupport;
import com.moonligh.caseanalysis.service.caseanalysis.MaterialSyncPackResolver;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

class SyncStageMaterialSpiTest {

    @Test
    void refreshUsesMaterialResolverInsteadOfDirectRebuild() {
        CaseAnalysisSupport support = mock(CaseAnalysisSupport.class);
        CaseAnalysisSessionRepository repo = mock(CaseAnalysisSessionRepository.class);
        AttachmentService attachments = mock(AttachmentService.class);
        MaterialSyncPackResolver resolver = mock(MaterialSyncPackResolver.class);

        AttachmentSyncPack requested = new AttachmentSyncPack();
        requested.setAttachmentId("att-contract");
        requested.setFileName("采购合同.pdf");

        AttachmentSyncPack resolved = new AttachmentSyncPack();
        resolved.setAttachmentId("att-contract");
        resolved.setFileName("采购合同.pdf");
        resolved.setFactPackJson("{\"facts\":[]}");
        resolved.setMaterialCardStatus("COMPLETE");
        resolved.setOcrArtifactRevision("ocr:1");
        when(resolver.resolve("att-contract")).thenReturn(resolved);

        SyncStage stage = new SyncStage(support, repo, attachments, provider(resolver));
        SyncRunReq req = new SyncRunReq();
        req.setSessionId("s1");
        req.setAttachmentPacks(List.of(requested));
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("s1");
        CaseAnalysisContext ctx = new CaseAnalysisContext();
        ctx.setDoc(doc);
        ctx.setSyncReq(req);

        stage.run(ctx);

        verify(resolver).resolve("att-contract");
        verify(attachments, never()).rebuildSyncPack("att-contract");
        assertEquals("ocr:1", req.getAttachmentPacks().get(0).getOcrArtifactRevision());
        assertEquals(List.of("att-contract"), doc.getAttachmentIds());
        assertNull(doc.getStandaloneInputPack(), "P02/refresh 不能提前冻结或触发 P03");
        assertNull(doc.getOrganize(), "P02 必须停留在 Step 1");
    }

    private static ObjectProvider<MaterialSyncPackResolver> provider(MaterialSyncPackResolver resolver) {
        return new ObjectProvider<>() {
            @Override
            public MaterialSyncPackResolver getObject() {
                return resolver;
            }

            @Override
            public MaterialSyncPackResolver getObject(Object... args) {
                return resolver;
            }

            @Override
            public MaterialSyncPackResolver getIfAvailable() {
                return resolver;
            }

            @Override
            public MaterialSyncPackResolver getIfUnique() {
                return resolver;
            }
        };
    }
}
