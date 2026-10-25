package com.pairup.common.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

/**
 * Cấu hình trang Swagger (/swagger-ui.html). Khai báo kiểu xác thực "Bearer JWT" để trang có nút Authorize:
 * bấm Authorize, dán accessToken (không gõ chữ "Bearer ") thì mọi lần "Try it out" sau đó tự gửi kèm
 * header Authorization.
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(title = "PairUp API", version = "0.1"),
        security = @SecurityRequirement(name = "bearerAuth"))
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP,
        scheme = "bearer", bearerFormat = "JWT")
public class OpenApiConfig {
}
