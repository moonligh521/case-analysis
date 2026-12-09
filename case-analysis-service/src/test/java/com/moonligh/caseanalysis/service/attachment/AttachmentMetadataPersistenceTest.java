package com.moonligh.caseanalysis.service.attachment;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import com.moonligh.caseanalysis.infra.docparse.AttachmentMetaStore;
import org.junit.jupiter.api.Test;

class AttachmentMetadataPersistenceTest {

    @Test
    void saveFailurePropagatesSoOwningTransactionCanRollback() {
        AttachmentMetaStore store = mock(AttachmentMetaStore.class);
        AttachmentRecord record = AttachmentRecord.builder().attachmentId("attachment-1").build();
        doThrow(new IllegalStateException("database unavailable")).when(store).save(record);

        assertThrows(
                IllegalStateException.class,
                () -> AttachmentMetadataPersistence.save(store, record));
    }
}
