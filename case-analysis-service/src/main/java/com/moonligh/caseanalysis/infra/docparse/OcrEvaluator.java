package com.moonligh.caseanalysis.infra.docparse;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 可复现的离线 OCR 评测核心；不把引擎置信度当成正确率。 */
public final class OcrEvaluator {
    private static final Pattern AMOUNT=Pattern.compile("[0-9][0-9,]*(?:\\.[0-9]{1,2})?\\s*(?:元|万元|亿元)");
    private static final Pattern DATE=Pattern.compile("(?:19|20)\\d{2}[年./-]\\d{1,2}[月./-]\\d{1,2}日?");
    private static final Pattern CASE=Pattern.compile("[（(]\\d{4}[）)][^\\s，。]{1,24}号");
    private OcrEvaluator(){}
    public static OcrEvaluationMetrics evaluate(String truth,String actual){
        String t=normalize(truth),a=normalize(actual);int distance=levenshtein(t,a);
        return OcrEvaluationMetrics.builder().groundTruthCharacters(t.length())
                .characterErrorRate(t.isEmpty()?(a.isEmpty()?0:1):(double)distance/t.length())
                .lineRecall(lineRecall(truth,actual)).amountAccuracy(setAccuracy(values(AMOUNT,truth),values(AMOUNT,actual)))
                .dateAccuracy(setAccuracy(values(DATE,truth),values(DATE,actual)))
                .caseNumberAccuracy(setAccuracy(values(CASE,truth),values(CASE,actual))).build();
    }
    static int levenshtein(String a,String b){int[] prev=new int[b.length()+1],cur=new int[b.length()+1];for(int j=0;j<=b.length();j++)prev[j]=j;
        for(int i=1;i<=a.length();i++){cur[0]=i;for(int j=1;j<=b.length();j++)cur[j]=Math.min(Math.min(cur[j-1]+1,prev[j]+1),prev[j-1]+(a.charAt(i-1)==b.charAt(j-1)?0:1));int[] x=prev;prev=cur;cur=x;}return prev[b.length()];}
    private static double lineRecall(String truth,String actual){Set<String>t=lines(truth),a=lines(actual);if(t.isEmpty())return a.isEmpty()?1:0;long hit=t.stream().filter(a::contains).count();return(double)hit/t.size();}
    private static Set<String>lines(String s){Set<String>o=new LinkedHashSet<>();if(s!=null)for(String l:s.split("\\R")){String n=normalize(l);if(!n.isEmpty())o.add(n);}return o;}
    private static Set<String>values(Pattern p,String s){Set<String>o=new LinkedHashSet<>();Matcher m=p.matcher(s==null?"":s);while(m.find())o.add(normalize(m.group()));return o;}
    private static double setAccuracy(Set<String>truth,Set<String>actual){if(truth.isEmpty())return actual.isEmpty()?1:0;long hit=truth.stream().filter(actual::contains).count();return(double)hit/truth.size();}
    private static String normalize(String s){return s==null?"":s.replaceAll("\\s+","").trim();}
}
