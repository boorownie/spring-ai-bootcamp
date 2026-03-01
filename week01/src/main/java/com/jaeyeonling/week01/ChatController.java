package com.jaeyeonling.week01;

/**
 * FAQ 챗봇의 REST API.
 *
 * POST /api/chat 엔드포인트를 구현하세요:
 * 1. 사용자로부터 질문을 받습니다
 * 2. 관련 FAQ 내용을 찾습니다
 * 3. LLM으로 답변을 생성합니다
 * 4. 토큰 사용량과 함께 답변을 반환합니다
 */

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping("/chat")
    public ResponseEntity<ChatResponse> chat(@RequestBody ChatRequest request) {
        if (request.question() == null || request.question().isBlank()) {
            return ResponseEntity.badRequest().build();
        }

        try {
            return ResponseEntity.ok(chatService.answer(request.question()));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().build();
        }
    }

    public record ChatRequest(String question) {}

    public record ChatResponse(
        String answer,
        TokenUsage tokenUsage
    ) {}

    public record TokenUsage(
        int promptTokens,
        int completionTokens,
        int totalTokens
    ) {}
}
