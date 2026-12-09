package com.moonligh.caseanalysis.service.attachment;

import com.moonligh.caseanalysis.infra.docparse.AttachmentMetaStore;

final class AttachmentMetadataPersistence {
    private AttachmentMetadataPersistence() {}

    static void save(AttachmentMetaStore store, AttachmentRecord record) {
        if (store != null && record != null) {
            store.save(record);
        }
    }
}
