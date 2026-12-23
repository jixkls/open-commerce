package org.opencommerce.identity.mapper;

import org.mapstruct.Mapper;
import org.opencommerce.identity.dto.AdminUserResponse;
import org.opencommerce.identity.entity.AdminUser;

@Mapper(componentModel = "spring")
public interface AdminUserMapper {

    AdminUserResponse toResponse(AdminUser adminUser);
}
