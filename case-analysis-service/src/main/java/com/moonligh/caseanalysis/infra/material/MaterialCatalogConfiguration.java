package com.moonligh.caseanalysis.infra.material;

import com.moonligh.caseanalysis.common.core.storage.ObjectStoragePort;
import com.moonligh.caseanalysis.infra.docparse.MaterialUserRevisionService;
import com.moonligh.caseanalysis.material.OcrArtifactService;
import com.moonligh.caseanalysis.material.PersistentMaterialCatalog;
import com.moonligh.caseanalysis.material.PersistentOcrArtifactService;
import com.moonligh.caseanalysis.service.p01p02.MaterialConfirmationService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 生产材料目录：MinIO 存原件，确认稿走 JDBC。InMemory 只留测试。
 */
@Configuration
public class MaterialCatalogConfiguration {

    @Bean
    public PersistentMaterialCatalog persistentMaterialCatalog(
            ObjectStoragePort objectStoragePort,
            MaterialUserRevisionService revisionService,
            MaterialConfirmationService confirmationService) {
        return new PersistentMaterialCatalog(objectStoragePort, revisionService, confirmationService);
    }

    @Bean
    public OcrArtifactService ocrArtifactService(PersistentMaterialCatalog persistentMaterialCatalog) {
        return new PersistentOcrArtifactService(persistentMaterialCatalog);
    }
}
