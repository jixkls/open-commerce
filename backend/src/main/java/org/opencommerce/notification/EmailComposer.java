package org.opencommerce.notification;

import org.opencommerce.notification.dto.ComposedEmail;
import org.opencommerce.notification.dto.EmailContext;

/**
 * Builds the subject and HTML of one e-mail template. Each template has exactly one composer bean.
 */
public interface EmailComposer {

    String template();

    ComposedEmail compose(EmailContext context);
}
