package org.opencommerce.catalog.helper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.opencommerce.shared.error.BusinessException;

class VariantOptionsHelperTest {

    @Test
    void returnsEmptyObjectForNullOrEmptyAndParsesBack() {
        assertThat(VariantOptionsHelper.toCanonicalJson(null)).isEqualTo("{}");
        assertThat(VariantOptionsHelper.toCanonicalJson(Map.of())).isEqualTo("{}");
        assertThat(VariantOptionsHelper.fromJson(null)).isEmpty();
        assertThat(VariantOptionsHelper.fromJson("   ")).isEmpty();
        assertThat(VariantOptionsHelper.fromJson("{}")).isEmpty();
    }

    @Test
    void sortsKeysAndTrimsWhitespaceCanonically() {
        Map<String, String> input = new LinkedHashMap<>();
        input.put(" Tamanho ", " M ");
        input.put("Cor", " Preta");

        String json = VariantOptionsHelper.toCanonicalJson(input);

        assertThat(json).isEqualTo("{\"Cor\":\"Preta\",\"Tamanho\":\"M\"}");
        assertThat(VariantOptionsHelper.fromJson(json))
                .containsExactly(Map.entry("Cor", "Preta"), Map.entry("Tamanho", "M"));
    }

    @Test
    void rejectsBlankDuplicateOversizedOrTooManyOptions() {
        assertThatThrownBy(() -> VariantOptionsHelper.toCanonicalJson(Map.of(" ", "M")))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("invalid-variant-options");

        assertThatThrownBy(() -> VariantOptionsHelper.toCanonicalJson(Map.of("Cor", "  ")))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("invalid-variant-options");

        Map<String, String> duplicates = new LinkedHashMap<>();
        duplicates.put("Cor", "Preta");
        duplicates.put(" Cor ", "Branca");
        assertThatThrownBy(() -> VariantOptionsHelper.toCanonicalJson(duplicates))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("invalid-variant-options");

        assertThatThrownBy(() -> VariantOptionsHelper.toCanonicalJson(Map.of("K", "a".repeat(101))))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("invalid-variant-options");

        Map<String, String> tooMany = IntStream.range(0, 21)
                .boxed()
                .collect(Collectors.toMap(i -> "k" + i, i -> "v" + i));
        assertThatThrownBy(() -> VariantOptionsHelper.toCanonicalJson(tooMany))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("invalid-variant-options");
    }
}
