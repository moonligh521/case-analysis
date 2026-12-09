package com.moonligh.caseanalysis.infra.docparse;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/** 无模型依赖的页质量基线；分数用于路由和审核，不宣称为正确率。 */
public final class PageQualityAnalyzer {

    private PageQualityAnalyzer() {}

    public static PageQualityProfile analyze(int pageNo, byte[] png, String nativeQuality) {
        try {
            BufferedImage image = png == null ? null : ImageIO.read(new ByteArrayInputStream(png));
            if (image == null) return empty(pageNo, nativeQuality, "IMAGE_DECODE_FAILED");
            int w=image.getWidth(), h=image.getHeight();
            long sum=0, sumSq=0; int n=0; long lapSum=0, lapSq=0; int lapN=0;
            for(int y=1;y<h-1;y+=2){for(int x=1;x<w-1;x+=2){int g=gray(image.getRGB(x,y));sum+=g;sumSq+=(long)g*g;n++;
                int lap=4*g-gray(image.getRGB(x-1,y))-gray(image.getRGB(x+1,y))-gray(image.getRGB(x,y-1))-gray(image.getRGB(x,y+1));
                lapSum+=lap;lapSq+=(long)lap*lap;lapN++;}}
            double mean=n==0?0:(double)sum/n;
            double contrast=n==0?0:Math.sqrt(Math.max(0,(double)sumSq/n-mean*mean));
            double lapMean=lapN==0?0:(double)lapSum/lapN;
            double blur=lapN==0?0:Math.max(0,(double)lapSq/lapN-lapMean*lapMean);
            List<String> flags=new ArrayList<>();
            if(blur<80)flags.add("BLUR"); if(contrast<28)flags.add("LOW_CONTRAST");
            if(mean<55)flags.add("TOO_DARK"); if(mean>235)flags.add("TOO_BRIGHT");
            boolean blank=contrast<8&&mean>230;
            if(blank)flags.add("LIKELY_BLANK");
            return PageQualityProfile.builder().pageNo(pageNo).width(w).height(h).blurScore(blur)
                    .brightnessScore(mean/255.0).contrastScore(contrast/128.0)
                    .textLayerTrustScore(nativeTrust(nativeQuality)).likelyBlank(blank).likelyPhoto(false)
                    .qualityFlags(List.copyOf(flags)).build();
        } catch(Exception e){return empty(pageNo,nativeQuality,"QUALITY_ANALYZE_FAILED");}
    }

    private static PageQualityProfile empty(int pageNo,String quality,String flag){return PageQualityProfile.builder()
            .pageNo(pageNo).textLayerTrustScore(nativeTrust(quality)).qualityFlags(List.of(flag)).build();}
    private static double nativeTrust(String q){if(q==null)return 0;return switch(q){case "GOOD"->1.0;case "THIN"->0.55;case "POOR"->0.2;default->0.0;};}
    private static int gray(int rgb){return ((((rgb>>16)&255)*77)+(((rgb>>8)&255)*150)+((rgb&255)*29))>>8;}
}
