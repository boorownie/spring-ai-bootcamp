package com.jaeyeonling.week02;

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
 * Week02 설정.
 *
 * 1. ChunkingStrategy Bean 등록 — TokenWindowChunker(300, 50) 사용
 * 2. extra_body 버그 우회 — Week01과 동일한 RestClient 인터셉터
 */
@Configuration
public class Week02Config {

    // ── ChunkingStrategy ─────────────────────────────────────

    @Bean
    public ChunkingStrategy chunkingStrategy() {
        // TokenWindowChunker: 오버랩으로 경계 컨텍스트 보존
        // MarkdownHeaderChunker로 교체하면 기준선 비교 가능
        return new TokenWindowChunker(300, 50);
    }

    // ── extra_body 버그 우회 ──────────────────────────────────

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Bean
    public RestClient.Builder restClientBuilder() {
        return RestClient.builder()
                .requestInterceptor(extraBodyRemovingInterceptor());
    }

    private ClientHttpRequestInterceptor extraBodyRemovingInterceptor() {
        return (HttpRequest request, byte[] body, ClientHttpRequestExecution execution) ->
                execution.execute(request, removeExtraBody(body));
    }

    private byte[] removeExtraBody(byte[] body) {
        if (body == null || body.length == 0) return body;
        try {
            var root = objectMapper.readTree(body);
            if (root instanceof ObjectNode objectNode && objectNode.has("extra_body")) {
                objectNode.remove("extra_body");
                return objectMapper.writeValueAsBytes(objectNode);
            }
        } catch (Exception ignored) {
        }
        return body;
    }
}
