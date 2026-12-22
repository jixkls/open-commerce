package org.opencommerce.shared.persistence;

/**
 * Resolves the actor recorded on Hibernate Envers revisions and domain history rows.
 * Identity replaces the default {@link SystemActorProvider} once admin authentication is added.
 */
public interface CurrentActorProvider {

    String currentActor();
}
