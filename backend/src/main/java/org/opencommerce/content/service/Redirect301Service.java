package org.opencommerce.content.service;

import java.util.List;
import java.util.UUID;
import org.opencommerce.content.dto.AdminRedirectResponse;
import org.opencommerce.content.dto.CreateRedirectRequest;
import org.opencommerce.content.dto.StoreRedirectResponse;
import org.opencommerce.content.dto.UpdateRedirectRequest;
import org.opencommerce.content.entity.Redirect301;
import org.opencommerce.content.helper.RedirectPathHelper;
import org.opencommerce.content.mapper.Redirect301Mapper;
import org.opencommerce.content.repository.Redirect301Repository;
import org.opencommerce.shared.error.BusinessException;
import org.opencommerce.shared.error.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Redirect301Service {

    private final Redirect301Repository repository;
    private final Redirect301Mapper mapper;

    public Redirect301Service(Redirect301Repository repository, Redirect301Mapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public List<AdminRedirectResponse> listForAdmin(String search, Boolean active) {
        return repository.findAllFiltered(search, active).stream()
                .map(mapper::toAdminResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public AdminRedirectResponse getForAdmin(UUID id) {
        return mapper.toAdminResponse(findById(id));
    }

    @Transactional(readOnly = true)
    public List<StoreRedirectResponse> listActiveForStore() {
        return repository.findAllByActiveTrueOrderBySourcePathAsc().stream()
                .map(mapper::toStoreResponse)
                .toList();
    }

    @Transactional
    public AdminRedirectResponse create(CreateRedirectRequest request) {
        String sourcePath = RedirectPathHelper.normalizeSourcePath(request.sourcePath());
        String targetPath = RedirectPathHelper.normalizeTargetPath(request.targetPath());
        boolean active = request.active() == null || request.active();

        validateNoSelfRedirect(sourcePath, targetPath);
        if (repository.existsBySourcePath(sourcePath)) {
            throw new BusinessException("redirect-source-duplicate",
                    "A redirect for this source path already exists");
        }
        if (active) {
            validateNoActiveLoopOrChain(sourcePath, targetPath, null);
        }

        Redirect301 saved = repository.saveAndFlush(new Redirect301(sourcePath, targetPath, active));
        return mapper.toAdminResponse(saved);
    }

    @Transactional
    public AdminRedirectResponse update(UUID id, UpdateRedirectRequest request) {
        Redirect301 existing = findById(id);
        String sourcePath = RedirectPathHelper.normalizeSourcePath(request.sourcePath());
        String targetPath = RedirectPathHelper.normalizeTargetPath(request.targetPath());
        boolean active = request.active();

        validateNoSelfRedirect(sourcePath, targetPath);
        if (repository.existsBySourcePathAndIdNot(sourcePath, id)) {
            throw new BusinessException("redirect-source-duplicate",
                    "A redirect for this source path already exists");
        }
        if (active) {
            validateNoActiveLoopOrChain(sourcePath, targetPath, id);
        }

        existing.update(sourcePath, targetPath, active);
        return mapper.toAdminResponse(repository.saveAndFlush(existing));
    }

    @Transactional
    public AdminRedirectResponse updateStatus(UUID id, boolean active) {
        Redirect301 existing = findById(id);
        if (active && !existing.isActive()) {
            validateNoSelfRedirect(existing.getSourcePath(), existing.getTargetPath());
            validateNoActiveLoopOrChain(existing.getSourcePath(), existing.getTargetPath(), id);
        }
        existing.setActive(active);
        return mapper.toAdminResponse(repository.saveAndFlush(existing));
    }

    private Redirect301 findById(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new NotFoundException("redirect-not-found", "Redirect not found"));
    }

    private void validateNoSelfRedirect(String sourcePath, String targetPath) {
        String targetPathname = RedirectPathHelper.extractPathname(targetPath);
        if (sourcePath.equals(targetPathname)) {
            throw new BusinessException("redirect-loop", "Source and target paths must be different");
        }
    }

    private void validateNoActiveLoopOrChain(String sourcePath, String targetPath, UUID excludeId) {
        String targetPathname = RedirectPathHelper.extractPathname(targetPath);
        if (repository.existsActiveRuleMapping(targetPathname, sourcePath, excludeId)) {
            throw new BusinessException("redirect-loop",
                    "Redirect would create a loop with an existing rule");
        }
        if (repository.existsActiveWithSourcePath(targetPathname, excludeId)
                || repository.existsActiveWithTargetPathname(sourcePath, excludeId)) {
            throw new BusinessException("redirect-chain",
                    "Redirect would create a chain with an existing rule");
        }
    }
}
