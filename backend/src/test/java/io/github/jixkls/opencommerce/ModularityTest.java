package io.github.jixkls.opencommerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.importer.ImportOption;
import io.github.jixkls.testfixture.violation.ViolationFixtureApplication;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.core.Violations;

class ModularityTest {

    @Test
    void verifiesModuleStructure() {
        var modules = ApplicationModules.of(OpenCommerceApplication.class);

        assertThat(modules.stream().map(ApplicationModule::getIdentifier).map(Object::toString))
                .containsExactlyInAnyOrder("catalog", "customer", "cart", "order", "payment", "shipping", "fiscal",
                        "marketing", "content", "review", "notification", "storage", "channel", "identity", "shared");
        modules.verify();
    }

    @Test
    void detectsIllegalCrossModuleAccess() {
        var fixture = ApplicationModules.of(ViolationFixtureApplication.class, new ImportOption.OnlyIncludeTests());

        assertThatThrownBy(fixture::verify).isInstanceOf(Violations.class);
    }
}
