package com.moonligh.caseanalysis.infra.export;

/** 案情成果导出 Word。实现留在 start，避免 analysis 依赖 MinIO。 */
public interface DocxExportPort {

    DocxExportResult exportAndPresign(String content, String fileName);
}
