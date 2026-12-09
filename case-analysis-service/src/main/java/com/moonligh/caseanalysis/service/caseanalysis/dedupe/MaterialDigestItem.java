package com.moonligh.caseanalysis.service.caseanalysis.dedupe;

/**
 * L1 材料 digest 条目：id + 入模摘录文本。
 */
public class MaterialDigestItem {

    /** 材料或附件标识，便于日志与 dedupeOf 追溯。 */
    private String id;

    /** 识别 digest / 摘录正文。 */
    private String text;

    /** 无参构造，供序列化或手动组装。 */
    public MaterialDigestItem() {}

    /** 构造带 id 与 text 的条目。 */
    public MaterialDigestItem(String id, String text) {
        this.id = id;
        this.text = text;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }
}
