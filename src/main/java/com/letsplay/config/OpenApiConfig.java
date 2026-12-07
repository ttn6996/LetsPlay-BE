package com.letsplay.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {
    @Bean
    OpenAPI letsPlayOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Let's Play API")
                        .version("v1")
                        .description("API được chia theo nghiệp vụ: tài khoản, phòng & lời mời, ảnh & khoảnh khắc, bạn bè & nhắn tin, và hệ thống."))
                .components(new Components().addSecuritySchemes("GuestSession",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP)
                                .scheme("bearer").bearerFormat("Opaque session token")));
    }

    @Bean
    GroupedOpenApi allApi() {
        return GroupedOpenApi.builder()
                .group("00 - Tất cả API")
                .pathsToMatch("/api/**")
                .build();
    }

    @Bean
    GroupedOpenApi accountsApi() {
        return GroupedOpenApi.builder()
                .group("01 - Tài khoản")
                .pathsToMatch("/api/auth/**")
                .build();
    }

    @Bean
    GroupedOpenApi roomsApi() {
        return GroupedOpenApi.builder()
                .group("02 - Phòng & Lời mời")
                .pathsToMatch("/api/rooms/**", "/api/room-invitations/**", "/api/me/room-invitations", "/api/me/notifications/**")
                .build();
    }

    @Bean
    GroupedOpenApi mediaAndMomentsApi() {
        return GroupedOpenApi.builder()
                .group("03 - Ảnh, Khoảnh khắc & Album")
                .pathsToMatch(
                        "/api/media/**",
                        "/api/media-assets/**",
                        "/api/moments/**",
                        "/api/me/moments",
                        "/api/photo-feed",
                        "/api/public/photos",
                        "/api/albums/**",
                        "/api/placements/**",
                        "/api/photo-comments/**",
                        "/api/album-comments/**"
                )
                .build();
    }

    @Bean
    GroupedOpenApi socialAndChatApi() {
        return GroupedOpenApi.builder()
                .group("04 - Bạn bè & Nhắn tin")
                .pathsToMatch(
                        "/api/friends/**",
                        "/api/users/**",
                        "/api/conversations/**",
                        "/api/messages/**",
                        "/api/me/unread-summary"
                )
                .build();
    }

    @Bean
    GroupedOpenApi systemApi() {
        return GroupedOpenApi.builder()
                .group("05 - Hệ thống & Cron")
                .pathsToMatch("/api/system/**")
                .build();
    }
}
