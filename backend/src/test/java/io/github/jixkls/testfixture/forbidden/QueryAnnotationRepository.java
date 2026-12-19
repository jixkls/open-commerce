package io.github.jixkls.testfixture.forbidden;

import org.springframework.data.jpa.repository.Query;

public interface QueryAnnotationRepository {

    @Query("select 1")
    int one();
}
