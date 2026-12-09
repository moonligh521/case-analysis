package com.moonligh.caseanalysis.infra.docparse;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 保守冲突检测：高风险值不按“更长文本”自动裁决。 */
public final class OcrResultReconciler {
    private static final Pattern RISK = Pattern.compile("[（(]\\d{4}[）)][^\\s，。]{1,24}号|(?:人民币)?\\s*[0-9][0-9,]*(?:\\.[0-9]{1,2})?\\s*(?:元|万元|亿元)|(?:19|20)\\d{2}[年./-]\\d{1,2}[月./-]\\d{1,2}日?");
    private OcrResultReconciler() {}

    public static List<OcrConflict> reconcile(List<RecognizedPage> pages) {
        List<OcrConflict> out=new ArrayList<>(); if(pages==null)return out;
        for(RecognizedPage p:pages){
            compare(out,p,p.getNativeText(),p.getOcrText(),"NATIVE_PRIMARY_MISMATCH");
            compare(out,p,p.getOcrText(),p.getSecondaryOcrText(),"PRIMARY_SECONDARY_MISMATCH");
            compareBlocks(out,p);
        }return List.copyOf(out);
    }
    private static void compareBlocks(List<OcrConflict> out,RecognizedPage page){
        for(OcrBlockAlignment match:OcrBlockAligner.align(page.getBlocks(),page.getSecondaryBlocks())){
            String left=match.getPrimary().getRawText(),right=match.getSecondary().getRawText();
            if(match.getTextSimilarity()>=.98||values(left).equals(values(right)))continue;
            if(values(left).isEmpty()&&values(right).isEmpty())continue;
            out.add(OcrConflict.builder().conflictId("conf_"+hash(page.getPageNo()+":BLOCK:"+match.getPrimary().getBlockId()))
                    .pageNo(page.getPageNo()).bbox(match.getPrimary().getBbox()).conflictType("ALIGNED_BLOCK_MISMATCH")
                    .nativeValue(null).primaryValue(left).secondaryValue(right).selectedValue(null)
                    .selectionReason("同一原图区域主次 OCR 关键值不一致，需人工确认")
                    .confidence(match.getTextSimilarity()).requiresReview(true).build());
        }
    }
    private static void compare(List<OcrConflict> out,RecognizedPage p,String left,String right,String type){
        if(left==null||right==null||left.isBlank()||right.isBlank())return;
            Set<String> nativeValues=values(left),ocrValues=values(right);
            if(nativeValues.equals(ocrValues))return;
            Set<String> union=new LinkedHashSet<>(nativeValues);union.addAll(ocrValues);
            for(String value:union){boolean n=nativeValues.contains(value),o=ocrValues.contains(value);if(n==o)continue;
                out.add(OcrConflict.builder().conflictId("conf_"+hash(p.getPageNo()+":"+type+":"+value))
                        .pageNo(p.getPageNo()).conflictType(type)
                        .nativeValue(n?value:null).primaryValue(o?value:null).selectedValue(null)
                        .selectionReason("关键字段不一致，禁止自动选择").confidence(.35).requiresReview(true).build());
            }
    }
    private static Set<String> values(String text){Set<String>s=new LinkedHashSet<>();Matcher m=RISK.matcher(text);while(m.find())s.add(m.group().replaceAll("\\s+",""));return s;}
    private static String hash(String s){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))).substring(0,16);}catch(Exception e){return Integer.toHexString(s.hashCode());}}
}
