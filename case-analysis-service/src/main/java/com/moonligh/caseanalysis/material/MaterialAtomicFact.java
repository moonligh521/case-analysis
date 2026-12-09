package com.moonligh.caseanalysis.material;

import java.math.BigDecimal;

/** 已提取的页段原子事实。analysis 按 ID 取证，不读 OCR 原文表。 */
public record MaterialAtomicFact(
        String factId,
        String factType,
        String factKey,
        int pageFrom,
        int pageTo,
        String quoteText,
        BigDecimal confidence) {}
