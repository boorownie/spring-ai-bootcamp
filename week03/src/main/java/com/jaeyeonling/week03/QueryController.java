package com.jaeyeonling.week03;

/**
 * 인제스트된 문서를 쿼리하기 위한 REST 컨트롤러.
 *
 * Spring AI의 ChatClient와 VectorStore를 사용해 RAG를 구현합니다:
 * 1. 관련 청크를 위해 Qdrant 검색
 * 2. 컨텍스트로 프롬프트 보강
 * 3. LLM 호출
 * 4. 소스와 토큰 사용량과 함께 답변 반환
 */

import java.util.List;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class QueryController {

    private final ChatClient chatClient;
    private final VectorStore vectorStore;

    public QueryController(ChatClient.Builder chatClientBuilder, VectorStore vectorStore) {
        this.vectorStore = vectorStore;

        // TODO: RAG를 위한 기본 시스템 프롬프트로 ChatClient를 빌드하세요.
        //   Spring AI 1.1.2에서는 chatClientBuilder.defaultSystem(...)을 사용해
        //   시스템 프롬프트를 설정하세요. 실제 컨텍스트 주입은 아래
        //   query 메서드에서 수동으로 처리합니다.
        //   자세한 내용은 hints/HINT_03.md를 참고하세요.

        this.chatClient = chatClientBuilder.build();
    }

    @PostMapping("/query")
    public ResponseEntity<QueryResponse> query(@RequestBody QueryRequest request) {
        // 요청 검증
        if (request.question() == null || request.question().isBlank()) {
            return ResponseEntity.badRequest().build();
        }

        // VectorStore에서 관련 문서 검색
        List<Document> sources = vectorStore.similaritySearch(
                SearchRequest.builder().query(request.question()).topK(5).build()
        );

        // 검색된 문서로 컨텍스트 구성
        String context = sources.stream()
                .map(Document::getText)
                .collect(java.util.stream.Collectors.joining("\n\n"));

        // 컨텍스트를 시스템 프롬프트에 주입하여 LLM 호출
        org.springframework.ai.chat.model.ChatResponse response = chatClient.prompt()
                .system("다음 컨텍스트만을 사용하여 질문에 답하세요. " +
                        "컨텍스트에 없는 내용은 모른다고 답하세요.\n\n" + context)
                .user(request.question())
                .call()
                .chatResponse();

        // 답변 및 토큰 사용량 추출
        String answer = response.getResult().getOutput().getText();
        var usage = response.getMetadata().getUsage();

        // source 메타데이터를 소스 레이블로 변환
        List<String> sourceLabels = sources.stream()
                .map(doc -> (String) doc.getMetadata().getOrDefault("source", "unknown"))
                .distinct()
                .toList();

        return ResponseEntity.ok(new QueryResponse(
                answer,
                sourceLabels,
                new TokenUsage(
                        usage.getPromptTokens(),
                        usage.getCompletionTokens(),
                        usage.getTotalTokens()
                )
        ));
    }

    public record QueryRequest(String question) {}

    public record QueryResponse(
        String answer,
        List<String> sources,
        TokenUsage tokenUsage
    ) {}

    public record TokenUsage(
        long promptTokens,
        long completionTokens,
        long totalTokens
    ) {}
}
