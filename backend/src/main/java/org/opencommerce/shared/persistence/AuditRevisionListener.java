package org.opencommerce.shared.persistence;

import java.util.concurrent.atomic.AtomicReference;
import org.hibernate.envers.RevisionListener;
import org.springframework.stereotype.Component;

public class AuditRevisionListener implements RevisionListener {

    private static final AtomicReference<CurrentActorProvider> ACTOR_PROVIDER =
            new AtomicReference<>(() -> SystemActorProvider.SYSTEM_ACTOR);

    @Override
    public void newRevision(Object revisionEntity) {
        AuditRevision revision = (AuditRevision) revisionEntity;
        String actor = ACTOR_PROVIDER.get().currentActor();
        revision.setChangedBy(actor == null || actor.isBlank() ? SystemActorProvider.SYSTEM_ACTOR : actor);
    }

    @Component
    static class ActorProviderRegistrar {

        ActorProviderRegistrar(CurrentActorProvider actorProvider) {
            ACTOR_PROVIDER.set(actorProvider);
        }
    }
}
