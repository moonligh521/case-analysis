package com.moonligh.caseanalysis.material;

public interface AttachmentService {

    AttachmentRef initiateUpload(UploadCommand command);

    AttachmentRef completeUpload(String attachmentId, UploadCompleteCommand command);

    AttachmentRef get(String attachmentId);

    /** 接纳已有附件（兼容历史持久化记录），不重新生成 attachmentId。 */
    AttachmentRef adopt(AttachmentRef ref);

    void bind(AttachmentBindingCommand command);

    void unbind(String attachmentId, String bizType, String bizId);
}
