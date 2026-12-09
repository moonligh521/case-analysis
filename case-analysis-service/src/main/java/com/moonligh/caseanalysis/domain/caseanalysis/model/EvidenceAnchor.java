package com.moonligh.caseanalysis.domain.caseanalysis.model;

import lombok.Data;

/** 待核项关联的证据锚点；禁止仅用文件名而无页码/事实 ID。 */
@Data
public class EvidenceAnchor {
    private String fileId;
    private String fileName;
    private Integer pageFrom;
    private Integer pageTo;
    private String factId;
    private String quote;
}
