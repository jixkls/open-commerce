package org.opencommerce.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.opencommerce.shared.config.StoreProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@WebMvcTest(MetaController.class)
@AutoConfigureMockMvc(addFilters = false)
@EnableConfigurationProperties(StoreProperties.class)
class MetaControllerTest {

    @Autowired
    MockMvcTester mockMvc;

    @Test
    void returnsStoreNameAndCurrency() {
        assertThat(mockMvc.get().uri("/api/store/meta"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.name").isEqualTo("open-commerce");
                    assertThat(json).extractingPath("$.currency").isEqualTo("BRL");
                });
    }
}
