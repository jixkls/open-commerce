package io.github.jixkls.opencommerce.shared.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.querydsl.jpa.impl.JPAQueryFactory;
import io.github.jixkls.opencommerce.TestcontainersConfiguration;
import io.github.jixkls.testfixture.spike.QSpikeItem;
import io.github.jixkls.testfixture.spike.SpikeItem;
import io.github.jixkls.testfixture.spike.SpikeItemRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@DataJpaTest(properties = "spring.flyway.locations=classpath:db/migration,classpath:db/testfixture/spike")
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({TestcontainersConfiguration.class, QuerydslConfig.class})
class QuerydslCompatibilityIT {

    @TestConfiguration(proxyBeanMethods = false)
    @EntityScan("io.github.jixkls.testfixture.spike")
    @EnableJpaRepositories("io.github.jixkls.testfixture.spike")
    static class SpikePersistenceConfiguration {
    }

    @Autowired
    SpikeItemRepository repository;

    @Autowired
    JPAQueryFactory queryFactory;

    @Autowired
    TestEntityManager entityManager;

    @Test
    void filtersAndOrdersWithGeneratedQClass() {
        repository.saveAllAndFlush(List.of(new SpikeItem("b", 20), new SpikeItem("a", 10), new SpikeItem("c", 5)));
        var item = QSpikeItem.spikeItem;

        assertThat(queryFactory.select(item.name).from(item).where(item.quantity.goe(10))
                .orderBy(item.name.asc()).fetch()).containsExactly("a", "b");
    }

    @Test
    void conditionalUpdateRefusesWhenInsufficient() {
        var saved = repository.saveAndFlush(new SpikeItem("x", 3));
        var item = QSpikeItem.spikeItem;

        assertThat(queryFactory.update(item).set(item.quantity, item.quantity.subtract(5))
                .where(item.id.eq(saved.getId()), item.quantity.goe(5)).execute()).isZero();
        entityManager.clear();

        assertThat(repository.findById(saved.getId()).orElseThrow().getQuantity()).isEqualTo(3);
    }

    @Test
    void conditionalUpdateAppliesWhenSufficient() {
        var saved = repository.saveAndFlush(new SpikeItem("y", 5));
        var item = QSpikeItem.spikeItem;

        assertThat(queryFactory.update(item).set(item.quantity, item.quantity.subtract(5))
                .where(item.id.eq(saved.getId()), item.quantity.goe(5)).execute()).isEqualTo(1);
        entityManager.clear();

        assertThat(repository.findById(saved.getId()).orElseThrow().getQuantity()).isZero();
    }
}
