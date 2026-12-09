package com.moonligh.caseanalysis.material;

/** 已确认附件的不可变版本引用；案件事实集只消费该版本的原子事实。 */
public record MaterialAttachmentRef(String attachmentId, String materialVersion, String fileName) {}
