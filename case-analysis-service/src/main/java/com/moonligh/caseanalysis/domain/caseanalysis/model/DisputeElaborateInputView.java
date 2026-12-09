package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.List;
import java.util.Map;
import lombok.Data;

@Data
public class DisputeElaborateInputView {
    private List<Map<String, Object>> disputes; // slim: id,title,factBasis,retrievalQuery + relatedFactBullets
    private Map<String, Object> rules;
}
