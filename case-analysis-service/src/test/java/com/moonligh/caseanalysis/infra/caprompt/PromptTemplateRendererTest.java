package com.moonligh.caseanalysis.infra.caprompt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PromptTemplateRendererTest {

    @Test
    void rendersAllowedPlaceholders() {
        String tpl = "【文件】{{file_name}}\n{{confirmed_text}}";
        String out = PromptTemplateRenderer.render(
                tpl, Map.of("file_name", "合同.pdf", "confirmed_text", "正文"), List.of("file_name", "confirmed_text"));
        assertEquals("【文件】合同.pdf\n正文", out);
    }

    @Test
    void rejectsUnknownPlaceholder() {
        assertThrows(IllegalArgumentException.class, () ->
                PromptTemplateRenderer.render("{{evil}}", Map.of("evil", "x"), List.of("file_name")));
    }

    @Test
    void nullVarBecomesEmpty() {
        String out = PromptTemplateRenderer.render("{{file_name}}", Map.of(), List.of("file_name"));
        assertEquals("", out);
    }
}
