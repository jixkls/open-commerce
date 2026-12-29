package org.opencommerce.identity.service;

import java.util.Map;
import org.opencommerce.identity.entity.AdminUser;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Service;

@ConditionalOnWebApplication(type = Type.SERVLET)
@Service
public class AdminSessionInvalidator {

    private final FindByIndexNameSessionRepository<? extends Session> sessionRepository;

    public AdminSessionInvalidator(FindByIndexNameSessionRepository<? extends Session> sessionRepository) {
        this.sessionRepository = sessionRepository;
    }

    public void invalidateSessionsFor(String email) {
        String normalizedEmail = AdminUser.normalizeEmail(email);
        Map<String, ? extends Session> sessions = sessionRepository.findByPrincipalName(normalizedEmail);
        for (String sessionId : sessions.keySet()) {
            sessionRepository.deleteById(sessionId);
        }
    }

    public boolean sessionExists(String sessionId) {
        return sessionId != null && sessionRepository.findById(sessionId) != null;
    }
}
