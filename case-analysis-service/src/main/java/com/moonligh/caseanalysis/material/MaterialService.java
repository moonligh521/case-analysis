package com.moonligh.caseanalysis.material;

import java.util.List;

public interface MaterialService {

    MaterialJobRef recognize(String attachmentId, RecognitionOptions options);

    MaterialJobStatus getRecognitionStatus(String jobId);

    MaterialArtifact getLatestArtifact(String attachmentId);

    void confirm(String attachmentId, MaterialConfirmation confirmation);

    List<MaterialArtifact> listConfirmed(MaterialScope scope);
}
