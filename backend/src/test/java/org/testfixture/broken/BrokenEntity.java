package org.testfixture.broken;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "broken_unmapped_table")
public class BrokenEntity {

    @Id
    private UUID id;

    @Column(name = "missing_column", nullable = false)
    private String missingColumn;
}
