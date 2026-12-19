package io.github.jixkls.testfixture.forbidden;

import org.springframework.data.jpa.repository.NativeQuery;

public interface NativeQueryAnnotationRepository {

    @NativeQuery("select 1")
    int one();
}
