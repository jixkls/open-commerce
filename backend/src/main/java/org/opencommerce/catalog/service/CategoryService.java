package org.opencommerce.catalog.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.opencommerce.catalog.dto.AdminCategoryResponse;
import org.opencommerce.catalog.dto.CategoryRequest;
import org.opencommerce.catalog.entity.Category;
import org.opencommerce.catalog.mapper.CategoryMapper;
import org.opencommerce.catalog.repository.CategoryRepository;
import org.opencommerce.identity.AdminAuditLog;
import org.opencommerce.shared.error.BusinessException;
import org.opencommerce.shared.error.NotFoundException;
import org.opencommerce.shared.persistence.EntityHistoryReader;
import org.opencommerce.shared.persistence.EntityRevision;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryService {

    private final CategoryRepository repository;
    private final CategoryMapper mapper;
    private final EntityHistoryReader historyReader;
    private final AdminAuditLog auditLog;

    public CategoryService(CategoryRepository repository, CategoryMapper mapper, EntityHistoryReader historyReader,
            AdminAuditLog auditLog) {
        this.repository = repository;
        this.mapper = mapper;
        this.historyReader = historyReader;
        this.auditLog = auditLog;
    }

    @Transactional(readOnly = true)
    public List<AdminCategoryResponse> list() {
        return repository.findAllByOrderByDisplayOrderAscNameAsc().stream().map(mapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<EntityRevision> history(UUID id) {
        findById(id);
        return historyReader.read(Category.class, id, mapper::snapshot);
    }

    @Transactional
    public AdminCategoryResponse create(CategoryRequest request) {
        if (request.parentId() != null) {
            findById(request.parentId());
        }
        return save(new Category(), request, null);
    }

    @Transactional
    public AdminCategoryResponse update(UUID id, CategoryRequest request) {
        Category category = findById(id);
        if (request.parentId() != null && !request.parentId().equals(category.getParentId())) {
            validateMove(id, request.parentId());
        }
        return save(category, request, mapper.snapshot(category));
    }

    private void validateMove(UUID id, UUID parentId) {
        // Lock in a stable order so two concurrent moves cannot create a cycle together.
        Map<UUID, UUID> parents = new HashMap<>();
        for (Category category : repository.findAllByOrderByIdAsc()) {
            parents.put(category.getId(), category.getParentId());
        }
        if (!parents.containsKey(parentId)) {
            throw new NotFoundException("category-not-found", "Category not found");
        }
        for (UUID ancestor = parentId; ancestor != null; ancestor = parents.get(ancestor)) {
            if (id.equals(ancestor)) {
                throw new BusinessException("category-cycle", "A category cannot be its own ancestor");
            }
        }
    }

    private AdminCategoryResponse save(Category category, CategoryRequest request, Map<String, Object> before) {
        category.update(request.parentId(), request.name(), request.slug(), request.displayOrder(),
                request.seoTitle(), request.seoDescription(), request.active());
        Map<String, Object> after = mapper.snapshot(category);
        if (after.equals(before)) {
            return mapper.toResponse(category);
        }
        try {
            repository.saveAndFlush(category);
        } catch (DataIntegrityViolationException ex) {
            if (ex.getCause() instanceof ConstraintViolationException violation
                    && "category_slug_uk".equals(violation.getConstraintName())) {
                throw new BusinessException("category-slug-duplicate", "This category slug is already in use");
            }
            throw ex;
        } catch (OptimisticLockingFailureException ex) {
            throw new BusinessException("category-conflict", "The category changed. Reload and try again");
        }
        auditLog.record(before == null ? "CREATE_CATEGORY" : "UPDATE_CATEGORY", "Category",
                category.getId(), before, after);
        return mapper.toResponse(category);
    }

    private Category findById(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new NotFoundException("category-not-found", "Category not found"));
    }
}
