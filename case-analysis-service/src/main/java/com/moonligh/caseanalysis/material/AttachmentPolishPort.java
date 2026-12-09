package com.moonligh.caseanalysis.material;

/**
 * 起草侧「问题润色」的材料入口。实现放 draft，由 start 装配；material 不得依赖 draft。
 */
@FunctionalInterface
public interface AttachmentPolishPort {

    /**
     * 对 OCR 摘录做书面整理。失败应抛异常，由调用方记日志并不阻断上传。
     *
     * @param fileName 附件名
     * @param excerpt  截断后的识别文本
     * @return 润色正文，无内容时返回 null
     */
    String polishExcerpt(String fileName, String excerpt);
}
