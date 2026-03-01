package com.jaeyeonling.week01;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.RestClient;

import java.io.IOException;

/**
 * Spring AI 1.1.2의 extra_body 버그 우회 설정.
 *
 * 문제: ModelOptionsUtils.merge()가 OpenAiChatOptions를 JSON Map으로 직렬화할 때
 * "extra_body" 키가 생성되고, 이것이 ChatCompletionRequest의 @JsonAnySetter로 흡수된 뒤
 * @JsonAnyGetter로 최종 JSON에 포함되어 OpenAI API가 400을 반환함.
 *
 * 해결: RestClient 인터셉터를 통해 요청 본문에서 "extra_body" 키를 제거.
 */
@Configuration
public class OpenAiConfig {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Bean
    public RestClient.Builder restClientBuilder() {
        return RestClient.builder()
                .requestInterceptor(extraBodyRemovingInterceptor());
    }

    private ClientHttpRequestInterceptor extraBodyRemovingInterceptor() {
        return (HttpRequest request, byte[] body, ClientHttpRequestExecution execution) -> {
            byte[] filteredBody = removeExtraBody(body);
            return execution.execute(request, filteredBody);
        };
    }

    private byte[] removeExtraBody(byte[] body) {
        if (body == null || body.length == 0) {
            return body;
        }
        try {
            var root = objectMapper.readTree(body);
            if (root instanceof ObjectNode objectNode && objectNode.has("extra_body")) {
                objectNode.remove("extra_body");
                return objectMapper.writeValueAsBytes(objectNode);
            }
        } catch (Exception e) {
            // JSON 파싱 실패 시 원본 그대로 전송
        }
        return body;
    }
}
