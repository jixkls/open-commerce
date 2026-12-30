package org.opencommerce.content.repository;

import java.util.List;
import java.util.UUID;
import org.opencommerce.content.entity.Redirect301;
import org.springframework.data.jpa.repository.JpaRepository;

public interface Redirect301Repository extends JpaRepository<Redirect301, UUID>, Redirect301QueryRepository {

    boolean existsBySourcePath(String sourcePath);

    boolean existsBySourcePathAndIdNot(String sourcePath, UUID id);

    List<Redirect301> findAllByActiveTrueOrderBySourcePathAsc();
}
