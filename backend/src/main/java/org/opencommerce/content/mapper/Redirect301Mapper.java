package org.opencommerce.content.mapper;

import org.mapstruct.Mapper;
import org.opencommerce.content.dto.AdminRedirectResponse;
import org.opencommerce.content.dto.StoreRedirectResponse;
import org.opencommerce.content.entity.Redirect301;

@Mapper(componentModel = "spring")
public interface Redirect301Mapper {

    AdminRedirectResponse toAdminResponse(Redirect301 entity);

    StoreRedirectResponse toStoreResponse(Redirect301 entity);
}
