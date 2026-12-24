package org.opencommerce.content.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.envers.Audited;
import org.hibernate.envers.NotAudited;
import org.opencommerce.shared.persistence.BaseEntity;

@Entity
@Audited
@Table(name = "redirect_301")
public class Redirect301 extends BaseEntity {

    @Column(name = "source_path", nullable = false, length = 2048)
    private String sourcePath;

    @Column(name = "target_path", nullable = false, length = 2048)
    private String targetPath;

    @NotAudited
    @Column(name = "hit_count", nullable = false)
    private long hitCount;

    @Column(name = "active", nullable = false)
    private boolean active;

    protected Redirect301() {
    }

    public Redirect301(String sourcePath, String targetPath, boolean active) {
        this.sourcePath = sourcePath;
        this.targetPath = targetPath;
        this.hitCount = 0L;
        this.active = active;
    }

    public void update(String sourcePath, String targetPath, boolean active) {
        this.sourcePath = sourcePath;
        this.targetPath = targetPath;
        this.active = active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public String getSourcePath() {
        return sourcePath;
    }

    public String getTargetPath() {
        return targetPath;
    }

    public long getHitCount() {
        return hitCount;
    }

    public boolean isActive() {
        return active;
    }
}
