package io.github.jixkls.testfixture.forbidden;

import jakarta.persistence.NamedQuery;

@NamedQuery(name = "NamedQueryEntity.all", query = "select 1")
public class NamedQueryEntity {
}
