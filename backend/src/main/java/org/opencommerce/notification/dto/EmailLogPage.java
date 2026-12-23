package org.opencommerce.notification.dto;

import java.util.List;

public record EmailLogPage(List<EmailLogView> items, int page, int size, long totalElements) {
}
