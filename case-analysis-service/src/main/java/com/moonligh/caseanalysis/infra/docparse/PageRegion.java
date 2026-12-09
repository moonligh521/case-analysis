package com.moonligh.caseanalysis.infra.docparse;

import lombok.Builder;
import lombok.Value;

/**
 * 页内分区（P2）。bbox 为相对页图坐标 0–1。
 */
@Value
@Builder(toBuilder = true)
public class PageRegion {
    String regionId;
    int pageNo;
    PageLayoutKind kind;
    double bboxX;
    double bboxY;
    double bboxW;
    double bboxH;
    double confidence;
    String text;
    PageRecognizeStatus status;
    /** 裁剪后的区域图（临时，上传预览前可保留） */
    byte[] cropPng;
}
