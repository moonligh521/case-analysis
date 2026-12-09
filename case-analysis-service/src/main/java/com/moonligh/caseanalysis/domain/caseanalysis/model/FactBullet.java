package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

@Data
public class FactBullet {
    private String id;          // F01...
    private String text;        // ≤80 chars preferred
    private List<String> tags = new ArrayList<>(); // e.g. "conflict"
    /** MATERIAL | USER | INFERRED | PROJECT（律师 1.1/1.3） */
    private String sourceType;
    /** 来源文件名（可空） */
    private String fileName;
    /** 来源页码（可空） */
    private Integer page;
}
