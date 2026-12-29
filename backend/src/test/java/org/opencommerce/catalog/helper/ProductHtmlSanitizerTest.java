package org.opencommerce.catalog.helper;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ProductHtmlSanitizerTest {

    @Test
    void returnsNullForNullBlankOrEmptyAfterSanitization() {
        assertThat(ProductHtmlSanitizer.sanitize(null)).isNull();
        assertThat(ProductHtmlSanitizer.sanitize("   ")).isNull();
        assertThat(ProductHtmlSanitizer.sanitize("<script>alert(1)</script>")).isNull();
    }

    @Test
    void stripsScriptsEventHandlersIframesImagesAndUnsafeProtocols() {
        String dirty = """
                <p onclick="alert(1)">Hello</p>
                <script>alert('xss')</script>
                <img src="x" onerror="alert(2)">
                <iframe src="https://evil.example"></iframe>
                <a href="javascript:alert(3)" onmouseover="alert(4)">Click</a>
                <style>body{display:none}</style>
                """;

        String cleaned = ProductHtmlSanitizer.sanitize(dirty);

        assertThat(cleaned)
                .isNotNull()
                .contains("<p>Hello</p>")
                .contains("<a rel=\"noopener noreferrer\">Click</a>")
                .doesNotContain("<script")
                .doesNotContain("<img")
                .doesNotContain("<iframe")
                .doesNotContain("<style")
                .doesNotContain("onclick")
                .doesNotContain("onerror")
                .doesNotContain("onmouseover")
                .doesNotContain("javascript:");
    }

    @Test
    void preservesAllowedFormattingAndEnforcesSafeLinkRel() {
        String html = """
                <h2>Detalhes</h2>
                <p>Camiseta <strong>100% algodão</strong> com <em>toque macio</em>.</p>
                <ul><li>Confortável</li><li>Durável</li></ul>
                <p>Veja o <a href="https://example.com/guia">guia de medidas</a>.</p>
                """;

        String cleaned = ProductHtmlSanitizer.sanitize(html);

        assertThat(cleaned)
                .contains("<h2>Detalhes</h2>")
                .contains("<strong>100% algodão</strong>")
                .contains("<em>toque macio</em>")
                .contains("<ul><li>Confortável</li><li>Durável</li></ul>")
                .contains("href=\"https://example.com/guia\"")
                .contains("rel=\"noopener noreferrer\"");
    }
}
