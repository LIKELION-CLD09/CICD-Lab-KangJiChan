package com.example.booking.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {
    // API 문서 및 CSRF 헤더 설정
    @Bean
    OpenAPI bookingApi() {
        return new OpenAPI().info(new Info().title("공유 자원 예약 API").version("1")
                .description("POST /auth/login으로 로그인하면 브라우저가 세션을 유지합니다. "
                        + "변경 요청은 GET /auth/csrf 응답의 token을 Authorize에 입력한 후 실행하세요. "
                        + "다시 로그인하면 새 토큰을 입력하세요."))
                .components(new Components().addSecuritySchemes("CSRF", new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY).in(SecurityScheme.In.HEADER).name("X-CSRF-TOKEN")));
    }

    // 세션 보호가 필요한 변경 요청 표시
    @Bean
    OpenApiCustomizer csrfOperations() {
        return api -> api.getPaths().forEach((path, item) -> {
            if (path.equals("/auth/signup") || path.equals("/auth/login")) return;
            item.readOperationsMap().forEach((method, operation) -> {
                if (method != io.swagger.v3.oas.models.PathItem.HttpMethod.GET) {
                    operation.addSecurityItem(new SecurityRequirement().addList("CSRF"));
                }
            });
        });
    }
}
