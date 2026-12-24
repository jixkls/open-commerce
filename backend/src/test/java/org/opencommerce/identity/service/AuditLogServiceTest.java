package org.opencommerce.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.opencommerce.identity.dto.AuditLogPageResponse;
import org.opencommerce.identity.dto.AuditLogSearch;
import org.opencommerce.identity.repository.AuditLogQueries;

class AuditLogServiceTest {

    private final AuditLogQueries auditLogQueries = mock(AuditLogQueries.class);
    private final AuditLogService auditLogService = new AuditLogService(null, auditLogQueries, null, null);

    @Test
    void searchWithoutMatchesSkipsThePageQuery() {
        AuditLogSearch search = new AuditLogSearch("nobody", null, null, null, null, null);
        when(auditLogQueries.count(search)).thenReturn(0L);

        assertThat(auditLogService.search(search, 3, 20))
                .isEqualTo(new AuditLogPageResponse(List.of(), 3, 20, 0, 0));
        verify(auditLogQueries, never()).search(any(), anyLong(), anyInt());
    }
}
