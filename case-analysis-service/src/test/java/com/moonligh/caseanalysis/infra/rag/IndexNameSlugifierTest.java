package com.moonligh.caseanalysis.infra.rag;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * collection 命名片段单测。
 */
class IndexNameSlugifierTest {

    @Test
    void slugifyCivilCodeName() {
        String slug = IndexNameSlugifier.slugify("中华人民共和国民法典");
        assertEquals("zhrmghgmfd", slug);
    }

    @Test
    void slugifyBlank() {
        assertTrue(IndexNameSlugifier.slugify("").isEmpty());
        assertTrue(IndexNameSlugifier.slugify(null).isEmpty());
    }
}
