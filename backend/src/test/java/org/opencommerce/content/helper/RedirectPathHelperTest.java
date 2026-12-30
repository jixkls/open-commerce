package org.opencommerce.content.helper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.opencommerce.shared.error.BusinessException;

class RedirectPathHelperTest {

    @Test
    void normalizesValidSourcePaths() {
        assertThat(RedirectPathHelper.normalizeSourcePath("/old-product")).isEqualTo("/old-product");
        assertThat(RedirectPathHelper.normalizeSourcePath("/old-product/")).isEqualTo("/old-product");
        assertThat(RedirectPathHelper.normalizeSourcePath("  /category/shoes/  ")).isEqualTo("/category/shoes");
        assertThat(RedirectPathHelper.normalizeSourcePath("/")).isEqualTo("/");
    }

    @Test
    void normalizesValidTargetPathsWithOptionalQueryString() {
        assertThat(RedirectPathHelper.normalizeTargetPath("/new-product")).isEqualTo("/new-product");
        assertThat(RedirectPathHelper.normalizeTargetPath("/new-product/")).isEqualTo("/new-product");
        assertThat(RedirectPathHelper.normalizeTargetPath("/new-product/?utm_source=legacy"))
                .isEqualTo("/new-product?utm_source=legacy");
        assertThat(RedirectPathHelper.normalizeTargetPath("/?promo=1")).isEqualTo("/?promo=1");
    }

    @Test
    void extractsPathnameWithoutQueryString() {
        assertThat(RedirectPathHelper.extractPathname("/products/item?ref=1")).isEqualTo("/products/item");
        assertThat(RedirectPathHelper.extractPathname("/products/item")).isEqualTo("/products/item");
    }

    @Test
    void rejectsQueryStringInSourcePath() {
        assertThatThrownBy(() -> RedirectPathHelper.normalizeSourcePath("/old?ref=1"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", "invalid-redirect-path");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "   ",
            "old-product",
            "//evil.example/path",
            "///evil.example/path",
            "https://evil.example/path",
            "http://evil.example",
            "javascript:alert(1)",
            "/\\evil.example",
            "/a\\b",
            "/a//b",
            "/a/../b",
            "/a/./b",
            "/a#fragment",
            "/a b",
            "/a\tb",
            "/a\nb"
    })
    void rejectsUnsafeOrMalformedTargetPaths(String raw) {
        assertThatThrownBy(() -> RedirectPathHelper.normalizeTargetPath(raw))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", "invalid-redirect-path");
    }

    @Test
    void rejectsNullAndOverlongPaths() {
        assertThatThrownBy(() -> RedirectPathHelper.normalizeSourcePath(null))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", "invalid-redirect-path");

        String tooLong = "/" + "a".repeat(RedirectPathHelper.MAX_PATH_LENGTH);
        assertThatThrownBy(() -> RedirectPathHelper.normalizeTargetPath(tooLong))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", "invalid-redirect-path");
    }
}
