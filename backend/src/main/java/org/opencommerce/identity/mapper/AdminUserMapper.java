package org.opencommerce.identity.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.opencommerce.identity.dto.AdminUserDetailResponse;
import org.opencommerce.identity.dto.AdminUserResponse;
import org.opencommerce.identity.entity.AdminUser;

@Mapper(componentModel = "spring")
public interface AdminUserMapper {

    @Mapping(target = "modules", expression = "java(adminUser.effectiveModulesSorted())")
    AdminUserResponse toResponse(AdminUser adminUser);

    @Mapping(target = "modules", expression = "java(adminUser.effectiveModulesSorted())")
    AdminUserDetailResponse toDetailResponse(AdminUser adminUser);
}
