package com.wild.corp.adhesion.config;

import com.wild.corp.adhesion.security.CalendrierApiKeyAuthorization;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeIn;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.models.media.PasswordSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "API Adhésion",
                version = "v1",
                description = "Documentation des endpoints exposés par l'application Adhésion."
        )
)
@SecurityScheme(
        name = "bearerAuth",
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "JWT"
)
@SecurityScheme(
        name = "calendrierApiKey",
        type = SecuritySchemeType.APIKEY,
        in = SecuritySchemeIn.HEADER,
        paramName = CalendrierApiKeyAuthorization.HEADER
)
public class OpenApiConfiguration {

        @Bean
        public GroupedOpenApi allOpenApi() {
                String paths[] = {"/**"};
                return GroupedOpenApi.builder().group("1-all").pathsToMatch(paths)
                        .build();
        }

        @Bean
        public GroupedOpenApi ficheAdherentApi() {
                String paths[] = {
                        "/auth/signin",
                        "/tribu/getTribuByUuid",
                        "/user/getUserByMail",
                        "/activite/*/seances",
                        "/activite/calendrier/**",
                        "/param/agendas",
                        "/tribu/getTribuByUuid",
                        "/seance"
                };
                return GroupedOpenApi.builder().group("2-FicheAdhérent").pathsToMatch(paths)
                        .build();
        }

        @Bean
        public GroupedOpenApi calendrierExterneApi() {
                return GroupedOpenApi.builder()
                        .group("calendrier-externe")
                        .displayName("Calendrier externe")
                        .pathsToMatch(CalendrierApiKeyAuthorization.PATHS.toArray(String[]::new))
                        .addOperationCustomizer((operation, handler) -> operation.addParametersItem(new HeaderParameter()
                                .name(CalendrierApiKeyAuthorization.HEADER)
                                .description("Clé d'API pour ce test. Laisser vide si la clé est déjà renseignée dans Authorize.")
                                .required(false)
                                .schema(new PasswordSchema())))
                        .addOpenApiCustomizer(openApi -> {
                                openApi.getInfo().setTitle("API du calendrier externe");
                                openApi.getComponents().getSecuritySchemes().remove("bearerAuth");
                        })
                        .build();
        }
}
