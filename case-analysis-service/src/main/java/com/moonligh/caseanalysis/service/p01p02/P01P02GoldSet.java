package com.moonligh.caseanalysis.service.p01p02;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record P01P02GoldSet(String caseId, double materialCompleteness, List<Field> fields) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Field(
            String fieldType,
            String normalizedValue,
            Integer pageNo,
            String fileName,
            boolean mustLocate,
            boolean presentInMaterial) {}

    public static P01P02GoldSet load(String classpath) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(classpath)) {
            if (in == null) {
                throw new IllegalArgumentException("找不到金标准：" + classpath);
            }
            return new ObjectMapper().readValue(in, P01P02GoldSet.class);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("读取金标准失败：" + classpath, e);
        }
    }
}
