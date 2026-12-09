package com.moonligh.caseanalysis.infra.docparse;

public interface PagePreprocessor {
    PreprocessResult process(int pageNo, byte[] originalPng, PageQualityProfile quality);
}
