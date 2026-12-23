package org.opencommerce.identity.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

public record AdminSessionResponse(@JsonInclude(JsonInclude.Include.NON_NULL) AdminUserResponse user) {
}
