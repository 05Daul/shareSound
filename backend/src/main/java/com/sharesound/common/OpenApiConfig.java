package com.sharesound.common;

import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

/**
 * 웹과 앱의 TypeScript 타입을 만들 API 스펙을 다듬는다. 코드에서 나온 그대로는 타입 생성에 쓰기 어려운 부분만 고친다.
 * 스펙은 docs/openapi.json에 저장되고 OpenApiSpecTest가 코드와 같은지 확인한다.
 */
@Configuration
public class OpenApiConfig {
    static final String BEARER = "bearer";

    /** 로그인이 필요한 경로는 사용자를 받는 {@code @AuthenticationPrincipal} 파라미터가 있는 메서드다. 따로 표시하지 않는다. */
    @Bean
    OperationCustomizer operationRules() {
        return (operation, handler) -> {
            String controller = handler.getBeanType().getSimpleName().replaceAll("Controller$", "");
            // 메서드 이름만으로는 list, get, delete가 겹쳐 list_1 같은 이름이 된다. 클래스 이름을 앞에 붙여 고정한다.
            operation.setOperationId(Character.toLowerCase(controller.charAt(0)) + controller.substring(1)
                    + Character.toUpperCase(handler.getMethod().getName().charAt(0)) + handler.getMethod().getName().substring(1));
            boolean secured = java.util.Arrays.stream(handler.getMethodParameters())
                    .anyMatch(p -> p.hasParameterAnnotation(AuthenticationPrincipal.class));
            if (secured) {
                operation.addSecurityItem(new SecurityRequirement().addList(BEARER));
                operation.getResponses().addApiResponse("401", new ApiResponse().description("로그인이 필요합니다."));
            }
            return operation;
        };
    }

    @Bean
    OpenApiCustomizer specRules() {
        return openApi -> {
            openApi.setInfo(new Info().title("shareSound API").version("v1"));
            // 기본 서버 주소는 요청 주소에서 만들어져 환경마다 달라진다. 상대 주소로 고정한다.
            openApi.setServers(List.of(new Server().url("/")));
            Components components = openApi.getComponents();
            components.addSecuritySchemes(BEARER, new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT"));

            Map<String, Schema> error = ModelConverters.getInstance().readAll(ErrorResponse.class);
            error.forEach(components::addSchemas);

            makeRequired(openApi);
            openApi.getPaths().values().forEach(item -> item.readOperations().forEach(this::fixResponses));
        };
    }

    /**
     * 응답의 필드는 서버가 항상 내려보내므로 모두 필수다. null이 될 수 있는 필드는 "필수이면서 null 가능"이라
     * 생성된 타입이 {@code string | null}이 된다. 요청의 필드는 null 가능 표시가 있으면 보내지 않아도 되는 선택이다.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void makeRequired(OpenAPI openApi) {
        Set<String> requests = requestSchemaNames(openApi);
        openApi.getComponents().getSchemas().forEach((name, schema) -> {
            Map<String, Schema> props = schema.getProperties();
            if (props == null) return;
            List<String> required = props.entrySet().stream()
                    .filter(e -> !requests.contains(name) || !isNullable(e.getValue()))
                    .map(Map.Entry::getKey)
                    .collect(Collectors.toCollection(ArrayList::new));
            schema.setRequired(required.isEmpty() ? null : required);
        });
    }

    /** 요청 본문(multipart의 파트 포함)에서 참조하는 스키마 이름. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Set<String> requestSchemaNames(OpenAPI openApi) {
        Set<String> names = new HashSet<>();
        openApi.getPaths().values().forEach(item -> item.readOperations().forEach(op -> {
            if (op.getRequestBody() == null || op.getRequestBody().getContent() == null) return;
            op.getRequestBody().getContent().values().forEach(media -> {
                Schema body = media.getSchema();
                if (body == null) return;
                addRef(names, body);
                if (body.getProperties() != null) ((Map<String, Schema>) body.getProperties()).values().forEach(p -> addRef(names, p));
            });
        }));
        return names;
    }

    @SuppressWarnings("rawtypes")
    private static void addRef(Set<String> names, Schema schema) {
        String ref = schema.get$ref();
        if (ref != null) names.add(ref.substring(ref.lastIndexOf('/') + 1));
    }

    @SuppressWarnings("rawtypes")
    private static boolean isNullable(Schema property) {
        return Boolean.TRUE.equals(property.getNullable()) || (property.getTypes() != null && property.getTypes().contains("null"));
    }

    /** 응답 형식을 정리하고 오류 본문을 모든 경로에 단다. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void fixResponses(Operation operation) {
        ApiResponses responses = operation.getResponses();
        responses.values().forEach(response -> {
            Content content = response.getContent();
            MediaType any = content == null ? null : content.remove("*/*");
            if (any != null) content.addMediaType("application/json", any); // 파일 응답은 컨트롤러에서 형식을 직접 적는다
        });
        Schema ref = new Schema().$ref("#/components/schemas/ErrorResponse");
        responses.addApiResponse("default", new ApiResponse().description("오류. 본문은 {\"message\": \"...\"}")
                .content(new Content().addMediaType("application/json", new MediaType().schema(ref))));
    }
}
