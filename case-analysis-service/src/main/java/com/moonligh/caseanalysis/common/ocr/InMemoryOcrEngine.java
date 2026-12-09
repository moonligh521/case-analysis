package com.moonligh.caseanalysis.common.ocr;

import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/** 进程内假引擎，供契约测试使用。 */
public final class InMemoryOcrEngine implements OcrEngine {

    private final ConcurrentHashMap<String, OcrEngineResult> replies = new ConcurrentHashMap<>();

    public void enqueue(String attachmentId, int pageNo, OcrEngineResult result) {
        replies.put(key(attachmentId, pageNo), result);
    }

    @Override
    public String engineCode() {
        return "memory";
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public OcrEngineResult recognize(OcrEngineRequest request) {
        Objects.requireNonNull(request, "request");
        OcrEngineResult result = replies.get(key(request.attachmentId(), request.pageNo()));
        if (result == null) {
            throw new LegalAiException(
                    "OCR_NOT_STUBBED", "no stub for " + request.attachmentId() + "#" + request.pageNo());
        }
        return result;
    }

    private static String key(String attachmentId, int pageNo) {
        return attachmentId + "#" + pageNo;
    }
}
