package org.opencommerce.shared.persistence;

import org.hibernate.envers.RevisionListener;
import org.springframework.stereotype.Component;

@Component
public class AuditRevisionListener implements RevisionListener {

    private final CurrentActorProvider actorProvider;

    public AuditRevisionListener(CurrentActorProvider actorProvider) {
        this.actorProvider = actorProvider;
    }

    @Override
    public void newRevision(Object revisionEntity) {
        AuditRevision revision = (AuditRevision) revisionEntity;
        String actor = actorProvider.currentActor();
        revision.setChangedBy(actor == null || actor.isBlank() ? SystemActorProvider.SYSTEM_ACTOR : actor);
    }
}
