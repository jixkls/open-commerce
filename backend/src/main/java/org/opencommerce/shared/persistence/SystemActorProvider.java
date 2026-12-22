package org.opencommerce.shared.persistence;

public class SystemActorProvider implements CurrentActorProvider {

    public static final String SYSTEM_ACTOR = "system";

    @Override
    public String currentActor() {
        return SYSTEM_ACTOR;
    }
}
