package com.moonligh.caseanalysis.analysis;

/** 已发布成果中的法源投影。不含 P11 内部对象。 */
public record PublishedAuthorityProjection(
        String authorityId, String lawName, String articleNo, String quotedTextDigest) {

    public PublishedAuthorityProjection {
        authorityId = authorityId == null ? "" : authorityId;
        lawName = lawName == null ? "" : lawName;
        articleNo = articleNo == null ? "" : articleNo;
        quotedTextDigest = quotedTextDigest == null ? "" : quotedTextDigest;
    }
}
