package io.github.jixkls.opencommerce;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OpenApiExportIT {

    private static final Path OPENAPI_JSON_PATH =
            Path.of("..", "packages", "api-client", "openapi.json").toAbsolutePath().normalize();

    @Autowired
    MockMvcTester mockMvc;

    @Test
    void exportsDeterministicSpec() throws IOException {
        byte[] firstResponse = fetchApiDocs();
        byte[] secondResponse = fetchApiDocs();

        assertThat(secondResponse).isEqualTo(firstResponse);

        assertThat(mockMvc.get().uri("/v3/api-docs"))
                .hasStatusOk()
                .bodyJson()
                .satisfies(json -> {
                    assertThat(json).extractingPath("$.paths['/api/store/meta']").isNotNull();
                    assertThat(json).extractingPath("$.servers[0].url").isEqualTo("/");
                });

        String specification = new String(firstResponse, StandardCharsets.UTF_8).stripTrailing() + "\n";
        Files.writeString(OPENAPI_JSON_PATH, specification, StandardCharsets.UTF_8);
    }

    private byte[] fetchApiDocs() {
        return mockMvc.get().uri("/v3/api-docs").exchange().getResponse().getContentAsByteArray();
    }
}
