package io.github.jixkls.testfixture.forbidden;

import jakarta.persistence.NamedNativeQuery;

@NamedNativeQuery(name = "NamedNativeQueryEntity.all", query = "select 1")
public class NamedNativeQueryEntity {
}
