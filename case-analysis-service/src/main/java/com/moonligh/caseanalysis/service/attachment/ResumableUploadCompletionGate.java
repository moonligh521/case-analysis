package com.moonligh.caseanalysis.service.attachment;

import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** Bounded in-process serialization layered over the durable upload-session completion record. */
final class ResumableUploadCompletionGate {
    private static final int STRIPE_COUNT = 64;
    private final Object[] stripes = new Object[STRIPE_COUNT];

    ResumableUploadCompletionGate() {
        for (int i = 0; i < stripes.length; i++) {
            stripes[i] = new Object();
        }
    }

    <T> T complete(
            String uploadId,
            Function<String, T> durableRead,
            BiConsumer<String, T> durableWrite,
            Supplier<T> register) {
        Object stripe = stripes[Math.floorMod(uploadId.hashCode(), stripes.length)];
        synchronized (stripe) {
            T replay = durableRead.apply(uploadId);
            if (replay != null) {
                return replay;
            }
            T created = register.get();
            durableWrite.accept(uploadId, created);
            return created;
        }
    }
}
