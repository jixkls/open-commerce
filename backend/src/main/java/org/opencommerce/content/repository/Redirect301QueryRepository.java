package org.opencommerce.content.repository;

import java.util.List;
import java.util.UUID;
import org.opencommerce.content.entity.Redirect301;

public interface Redirect301QueryRepository {

    List<Redirect301> findAllFiltered(String search, Boolean active);

    boolean existsActiveWithSourcePath(String sourcePath, UUID excludeId);

    boolean existsActiveWithTargetPathname(String pathname, UUID excludeId);

    boolean existsActiveRuleMapping(String sourcePath, String targetPathname, UUID excludeId);

    long incrementHitCountIfActive(UUID id);
}
