package hcm.auth.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Swagger UI lives at /swagger-ui.html; the raw spec at /v3/api-docs.
 * Both whitelisted in SecurityConfig.
 *
 * Every secured endpoint is documented with the "bearer" auth scheme; click
 * the "Authorize" button in Swagger UI and paste an access token to try
 * authenticated calls.
 */
@Configuration
public class OpenApiConfig {

    @Value("${platform.product-name:HCM Platform}")
    private String productName;

    @Value("${platform.support-email:support@hcmplatform.com}")
    private String supportEmail;

    @Bean
    public OpenAPI hcmAuthOpenAPI() {
        SecurityScheme bearer = new SecurityScheme()
                .type(SecurityScheme.Type.HTTP)
                .scheme("bearer")
                .bearerFormat("JWT")
                .description("RS256 access token issued by /api/auth/{platform|tenant}/login");

        return new OpenAPI()
                .info(new Info()
                        .title(productName + " — Auth Service")
                        .description("Authentication, authorisation, tenants, RBAC, sessions, audit and billing lifecycle.")
                        .version("v1")
                        .contact(new Contact().name("Platform support").email(supportEmail))
                        .license(new License().name("Proprietary")))
                .servers(List.of(
                        new Server().url("/").description("Current host")
                ))
                .components(new Components().addSecuritySchemes("bearer", bearer))
                .addSecurityItem(new SecurityRequirement().addList("bearer"));
    }
}
