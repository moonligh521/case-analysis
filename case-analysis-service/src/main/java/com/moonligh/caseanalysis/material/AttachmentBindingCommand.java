package com.moonligh.caseanalysis.material;

/** 将同一附件绑定到一个业务 scope。允许重复绑定不同 scope。 */
public record AttachmentBindingCommand(String attachmentId, String bizType, String bizId) {}
