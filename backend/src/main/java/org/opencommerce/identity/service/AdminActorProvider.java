package org.opencommerce.identity.service;

import org.opencommerce.shared.persistence.CurrentActorProvider;
import org.opencommerce.shared.persistence.SystemActorProvider;
import org.springframework.context.annotation.Primary;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
@Primary
public class AdminActorProvider implements CurrentActorProvider {

    @Override
    public String currentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || authentication instanceof AnonymousAuthenticationToken
                || !authentication.isAuthenticated()) {
            return SystemActorProvider.SYSTEM_ACTOR;
        }
        return authentication.getName();
    }
}
