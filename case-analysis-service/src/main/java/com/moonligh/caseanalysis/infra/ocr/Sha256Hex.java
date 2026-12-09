package com.moonligh.caseanalysis.infra.ocr;

import java.security.MessageDigest;
import java.util.HexFormat;

/** 材料/OCR 共用 SHA-256，避免引擎依赖 P01 编排类。 */
public final class Sha256Hex {

    private Sha256Hex() {}

    public static String of(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(bytes == null ? new byte[0] : bytes));
        } catch (Exception e) {
            return "";
        }
    }
}
