package org.opencommerce.notification.repository;

import org.opencommerce.notification.dto.EmailStatus;
import org.opencommerce.notification.entity.EmailLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface EmailLogRepositoryCustom {

    /**
     * Newest first. A {@code null} status or recipient filter is ignored; the recipient matches
     * ignoring case anywhere in the address.
     */
    Page<EmailLog> search(EmailStatus status, String recipientContains, Pageable pageable);
}
