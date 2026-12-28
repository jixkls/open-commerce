package org.opencommerce.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.opencommerce.catalog.dto.AdminCategoryResponse;
import org.opencommerce.catalog.dto.CreateCategoryRequest;
import org.opencommerce.catalog.dto.UpdateCategoryRequest;
import org.opencommerce.catalog.entity.Category;
import org.opencommerce.catalog.mapper.CategoryMapper;
import org.opencommerce.catalog.repository.CategoryRepository;
import org.opencommerce.identity.AdminAuditLog;
import org.opencommerce.shared.error.BusinessException;
import org.opencommerce.shared.error.NotFoundException;
import org.opencommerce.shared.persistence.EntityHistoryReader;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

class CategoryServiceTest {

    private CategoryRepository repository;
    private CategoryMapper mapper;
    private EntityHistoryReader historyReader;
    private AdminAuditLog auditLog;
    private CategoryService service;

    @BeforeEach
    void setUp() {
        repository = mock(CategoryRepository.class);
        mapper = Mappers.getMapper(CategoryMapper.class);
        historyReader = mock(EntityHistoryReader.class);
        auditLog = mock(AdminAuditLog.class);
        service = new CategoryService(repository, mapper, historyReader, auditLog);
    }

    @Test
    void createChecksParentNormalizesSeoAndRecordsAudit() {
        UUID parentId = UUID.randomUUID();
        UUID savedId = UUID.randomUUID();
        when(repository.findById(parentId)).thenReturn(Optional.of(category(parentId, null, "Parent", "parent", 0L)));
        when(repository.saveAndFlush(any(Category.class))).thenAnswer(invocation -> {
            Category category = invocation.getArgument(0);
            ReflectionTestUtils.setField(category, "id", savedId);
            return category;
        });

        AdminCategoryResponse response = service.create(new CreateCategoryRequest(
                parentId, "  Shirts  ", "shirts", 1, "   ", "", true));

        assertThat(response.id()).isEqualTo(savedId);
        assertThat(response.parentId()).isEqualTo(parentId);
        assertThat(response.name()).isEqualTo("Shirts");
        assertThat(response.seoTitle()).isNull();
        assertThat(response.seoDescription()).isNull();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> afterCaptor = ArgumentCaptor.forClass(Map.class);
        verify(auditLog).record(eq("CREATE_CATEGORY"), eq("Category"), eq(savedId), isNull(), afterCaptor.capture());
        assertThat(afterCaptor.getValue())
                .containsEntry("name", "Shirts")
                .containsEntry("seoTitle", null)
                .containsEntry("seoDescription", null);
    }

    @Test
    void updateRejectsStaleVersionBeforeValidatingMoveOrSaving() {
        UUID id = UUID.randomUUID();
        UUID newParentId = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.of(category(id, null, "Root", "root", 2L)));

        assertThatThrownBy(() -> service.update(id, new UpdateCategoryRequest(
                newParentId, "Root", "root", 0, null, null, true, 1L)))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("category-conflict");

        verify(repository, never()).findAllForUpdateByOrderByIdAsc();
        verify(repository, never()).saveAndFlush(any());
        verify(auditLog, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void updateSkipsSaveAndAuditWhenNothingChanged() {
        UUID id = UUID.randomUUID();
        Category existing = category(id, null, "Root", "root", 0L);
        when(repository.findById(id)).thenReturn(Optional.of(existing));

        AdminCategoryResponse response = service.update(id, new UpdateCategoryRequest(
                null, "  Root  ", "root", 0, "   ", "", true, 0L));

        assertThat(response.id()).isEqualTo(id);
        verify(repository, never()).saveAndFlush(any());
        verify(auditLog, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void updateRejectsDirectAndIndirectCyclesAndUnknownParent() {
        UUID rootId = UUID.randomUUID();
        UUID middleId = UUID.randomUUID();
        UUID leafId = UUID.randomUUID();
        UUID missingId = UUID.randomUUID();
        Category root = category(rootId, null, "Root", "root", 0L);
        Category middle = category(middleId, rootId, "Middle", "middle", 0L);
        Category leaf = category(leafId, middleId, "Leaf", "leaf", 0L);

        when(repository.findById(rootId)).thenReturn(Optional.of(root));
        when(repository.findAllForUpdateByOrderByIdAsc()).thenReturn(List.of(root, middle, leaf));

        assertThatThrownBy(() -> service.update(rootId, new UpdateCategoryRequest(
                rootId, "Root", "root", 0, null, null, true, 0L)))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("category-cycle");

        assertThatThrownBy(() -> service.update(rootId, new UpdateCategoryRequest(
                leafId, "Root", "root", 0, null, null, true, 0L)))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("category-cycle");

        assertThatThrownBy(() -> service.update(rootId, new UpdateCategoryRequest(
                missingId, "Root", "root", 0, null, null, true, 0L)))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("category-not-found");
    }

    @Test
    void saveTranslatesDeeplyWrappedSlugConstraintViolationAndRethrowsOthers() {
        ConstraintViolationException slugViolation = new ConstraintViolationException(
                "duplicate", new SQLException("unique"), "category_slug_uk");
        DataIntegrityViolationException wrapped = new DataIntegrityViolationException(
                "data integrity", new RuntimeException("outer", slugViolation));
        when(repository.saveAndFlush(any(Category.class))).thenThrow(wrapped);

        assertThatThrownBy(() -> service.create(new CreateCategoryRequest(
                null, "Dup", "dup", 0, null, null, true)))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("category-slug-duplicate");

        ConstraintViolationException otherViolation = new ConstraintViolationException(
                "other", new SQLException("check"), "category_display_order_ck");
        DataIntegrityViolationException unrelated = new DataIntegrityViolationException("other", otherViolation);
        when(repository.saveAndFlush(any(Category.class))).thenThrow(unrelated);

        assertThatThrownBy(() -> service.create(new CreateCategoryRequest(
                null, "Other", "other", 0, null, null, true)))
                .isSameAs(unrelated);
    }

    @Test
    void updateTranslatesOptimisticLockingFailureDuringMoveValidationToConflict() {
        UUID id = UUID.randomUUID();
        UUID newParentId = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.of(category(id, null, "Root", "root", 0L)));
        when(repository.findAllForUpdateByOrderByIdAsc()).thenThrow(new OptimisticLockingFailureException("concurrent update"));

        assertThatThrownBy(() -> service.update(id, new UpdateCategoryRequest(
                newParentId, "Root", "root", 0, null, null, true, 0L)))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("category-conflict");

        verify(repository, never()).saveAndFlush(any());
        verify(auditLog, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void updateTranslatesOptimisticLockingFailureOnFlushToConflict() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.of(category(id, null, "Root", "root", 0L)));
        when(repository.saveAndFlush(any(Category.class)))
                .thenThrow(new OptimisticLockingFailureException("concurrent update"));

        assertThatThrownBy(() -> service.update(id, new UpdateCategoryRequest(
                null, "Renamed", "root", 0, null, null, true, 0L)))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("category-conflict");

        verify(auditLog, never()).record(any(), any(), any(), any(), any());
    }

    private static Category category(UUID id, UUID parentId, String name, String slug, long version) {
        Category category = new Category();
        category.update(parentId, name, slug, 0, null, null, true);
        ReflectionTestUtils.setField(category, "id", id);
        ReflectionTestUtils.setField(category, "version", version);
        return category;
    }
}
