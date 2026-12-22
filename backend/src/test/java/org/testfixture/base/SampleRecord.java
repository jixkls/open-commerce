package org.testfixture.base;

import org.opencommerce.shared.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.envers.Audited;

@Entity
@Audited
@Table(name = "sample_record")
public class SampleRecord extends BaseEntity {

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    protected SampleRecord() {
    }

    public SampleRecord(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
