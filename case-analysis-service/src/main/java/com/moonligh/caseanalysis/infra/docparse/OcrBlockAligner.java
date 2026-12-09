package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 按原图坐标 IoU + 文本相似度贪心对齐主次 OCR 块。 */
public final class OcrBlockAligner {
    private OcrBlockAligner(){}
    public static List<OcrBlockAlignment> align(List<OcrTextBlock> primary,List<OcrTextBlock> secondary){
        if(primary==null||secondary==null)return List.of();List<OcrBlockAlignment> out=new ArrayList<>();Set<Integer>used=new HashSet<>();
        for(OcrTextBlock a:primary){int best=-1;double bestScore=0,bestIou=0,bestText=0;
            for(int i=0;i<secondary.size();i++){if(used.contains(i))continue;OcrTextBlock b=secondary.get(i);
                double iou=iou(a.getBbox(),b.getBbox()),sim=similarity(a.getNormalizedText(),b.getNormalizedText());
                double score=(a.getBbox()!=null&&b.getBbox()!=null)?iou*.7+sim*.3:sim;
                if(score>bestScore){best=i;bestScore=score;bestIou=iou;bestText=sim;}}
            if(best>=0&&(bestIou>=.15||bestText>=.55)){used.add(best);out.add(OcrBlockAlignment.builder().primary(a)
                    .secondary(secondary.get(best)).bboxIou(bestIou).textSimilarity(bestText).build());}}
        return List.copyOf(out);
    }
    static double iou(BoundingBox a,BoundingBox b){if(a==null||b==null)return 0;double x1=Math.max(a.getX(),b.getX()),y1=Math.max(a.getY(),b.getY());
        double x2=Math.min(a.getX()+a.getWidth(),b.getX()+b.getWidth()),y2=Math.min(a.getY()+a.getHeight(),b.getY()+b.getHeight());
        double inter=Math.max(0,x2-x1)*Math.max(0,y2-y1),union=a.getWidth()*a.getHeight()+b.getWidth()*b.getHeight()-inter;return union<=0?0:inter/union;}
    static double similarity(String a,String b){String x=norm(a),y=norm(b);if(x.isEmpty()||y.isEmpty())return 0;int d=OcrEvaluator.levenshtein(x,y);return Math.max(0,1d-(double)d/Math.max(x.length(),y.length()));}
    private static String norm(String s){return s==null?"":s.replaceAll("\\s+","").trim();}
}
