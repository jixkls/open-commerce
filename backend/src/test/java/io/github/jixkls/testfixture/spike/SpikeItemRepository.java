package io.github.jixkls.testfixture.spike;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SpikeItemRepository extends JpaRepository<SpikeItem, Long> {
}
