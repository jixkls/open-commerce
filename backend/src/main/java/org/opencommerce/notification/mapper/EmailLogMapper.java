package org.opencommerce.notification.mapper;

import org.mapstruct.Mapper;
import org.opencommerce.notification.dto.EmailLogView;
import org.opencommerce.notification.entity.EmailLog;

@Mapper(componentModel = "spring")
public interface EmailLogMapper {

    EmailLogView toView(EmailLog emailLog);
}
