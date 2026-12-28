package org.opencommerce.content.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.opencommerce.content.dto.AdminRedirectResponse;
import org.opencommerce.content.dto.CreateRedirectRequest;
import org.opencommerce.content.dto.UpdateRedirectRequest;
import org.opencommerce.content.entity.Redirect301;
import org.opencommerce.content.mapper.Redirect301Mapper;
import org.opencommerce.content.repository.Redirect301Repository;
import org.opencommerce.shared.error.BusinessException;
import org.opencommerce.shared.error.NotFoundException;

@ExtendWith(MockitoExtension.class)
class Redirect301ServiceTest {

    @Mock
    Redirect301Repository repository;

    Redirect301Service service;

    @BeforeEach
    void setUp() {
        Redirect301Mapper mapper = Mappers.getMapper(Redirect301Mapper.class);
        service = new Redirect301Service(repository, mapper);
    }

    @Test
    void createsNormalizedActiveRedirect() {
        when(repository.existsBySourcePath("/old")).thenReturn(false);
        when(repository.existsActiveRuleMapping("/new", "/old", null)).thenReturn(false);
        when(repository.existsActiveWithSourcePath("/new", null)).thenReturn(false);
        when(repository.existsActiveWithTargetPathname("/old", null)).thenReturn(false);
        when(repository.saveAndFlush(any(Redirect301.class))).thenAnswer(inv -> inv.getArgument(0));

        AdminRedirectResponse created = service.create(new CreateRedirectRequest("/old/", "/new/?utm=1", null));

        assertThat(created.sourcePath()).isEqualTo("/old");
        assertThat(created.targetPath()).isEqualTo("/new?utm=1");
        assertThat(created.active()).isTrue();
        assertThat(created.hitCount()).isZero();
    }

    @Test
    void rejectsDuplicateSourcePath() {
        when(repository.existsBySourcePath("/old")).thenReturn(true);

        assertThatThrownBy(() -> service.create(new CreateRedirectRequest("/old", "/new", true)))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", "redirect-source-duplicate");
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsSelfRedirectIncludingQueryTarget() {
        assertThatThrownBy(() -> service.create(new CreateRedirectRequest("/same", "/same", true)))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", "redirect-loop");

        assertThatThrownBy(() -> service.create(new CreateRedirectRequest("/same", "/same?x=1", true)))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", "redirect-loop");
    }

    @Test
    void rejectsDirectLoopBetweenActiveRules() {
        when(repository.existsBySourcePath("/b")).thenReturn(false);
        when(repository.existsActiveRuleMapping("/a", "/b", null)).thenReturn(true);

        assertThatThrownBy(() -> service.create(new CreateRedirectRequest("/b", "/a", true)))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", "redirect-loop");
    }

    @Test
    void rejectsChainWhereTargetIsExistingSource() {
        when(repository.existsBySourcePath("/a")).thenReturn(false);
        when(repository.existsActiveRuleMapping("/b", "/a", null)).thenReturn(false);
        when(repository.existsActiveWithSourcePath("/b", null)).thenReturn(true);

        assertThatThrownBy(() -> service.create(new CreateRedirectRequest("/a", "/b?src=1", true)))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", "redirect-chain");
    }

    @Test
    void rejectsChainWhereSourceIsExistingTarget() {
        when(repository.existsBySourcePath("/b")).thenReturn(false);
        when(repository.existsActiveRuleMapping("/c", "/b", null)).thenReturn(false);
        when(repository.existsActiveWithSourcePath("/c", null)).thenReturn(false);
        when(repository.existsActiveWithTargetPathname("/b", null)).thenReturn(true);

        assertThatThrownBy(() -> service.create(new CreateRedirectRequest("/b", "/c", true)))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", "redirect-chain");
    }

    @Test
    void allowsCreatingInactiveRuleWithoutActiveConflictCheck() {
        when(repository.existsBySourcePath("/b")).thenReturn(false);
        when(repository.saveAndFlush(any(Redirect301.class))).thenAnswer(inv -> inv.getArgument(0));

        AdminRedirectResponse created = service.create(new CreateRedirectRequest("/b", "/c", false));

        assertThat(created.active()).isFalse();
        verify(repository, never()).existsActiveRuleMapping(any(), any(), any());
        verify(repository, never()).existsActiveWithSourcePath(any(), any());
        verify(repository, never()).existsActiveWithTargetPathname(any(), any());
    }

    @Test
    void rejectsReactivatingRuleThatWouldCreateChain() {
        UUID id = UUID.randomUUID();
        Redirect301 existing = new Redirect301("/b", "/c", false);
        when(repository.findById(id)).thenReturn(Optional.of(existing));
        when(repository.existsActiveRuleMapping("/c", "/b", id)).thenReturn(false);
        when(repository.existsActiveWithSourcePath("/c", id)).thenReturn(true);

        assertThatThrownBy(() -> service.updateStatus(id, true))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", "redirect-chain");
        assertThat(existing.isActive()).isFalse();
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void updatesExistingRuleAndThrowsNotFoundWhenMissing() {
        UUID id = UUID.randomUUID();
        Redirect301 existing = new Redirect301("/old", "/new", true);
        when(repository.findById(id)).thenReturn(Optional.of(existing));
        when(repository.existsBySourcePathAndIdNot("/old-v2", id)).thenReturn(false);
        when(repository.existsActiveRuleMapping("/new-v2", "/old-v2", id)).thenReturn(false);
        when(repository.existsActiveWithSourcePath("/new-v2", id)).thenReturn(false);
        when(repository.existsActiveWithTargetPathname("/old-v2", id)).thenReturn(false);
        when(repository.saveAndFlush(existing)).thenReturn(existing);

        AdminRedirectResponse updated = service.update(id, new UpdateRedirectRequest("/old-v2/", "/new-v2/", true));
        assertThat(updated.sourcePath()).isEqualTo("/old-v2");
        assertThat(updated.targetPath()).isEqualTo("/new-v2");

        UUID missingId = UUID.randomUUID();
        when(repository.findById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.getForAdmin(missingId))
                .isInstanceOf(NotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "redirect-not-found");
    }
}
