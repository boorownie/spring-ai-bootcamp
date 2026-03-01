package com.jaeyeonling.week02;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.*;

/**
 * ChatService 단위 테스트.
 *
 * OpenAI API 호출이 없는 순수 로직만 검증합니다.
 * - buildSystemPrompt(): 프롬프트 구성 로직
 * - answerQuestion(): ChunkingStrategy 연동 (Mock 사용)
 */
class ChatServiceTest {

    private static final String SAMPLE_CONTEXT = """
            ### 배송은 얼마나 걸리나요?
            표준 배송은 영업일 기준 3-5일이 소요됩니다.
            익스프레스 배송은 3,000원에 익일 배송이 가능합니다.
            """;

    // ─────────────────────────────────────────────────────────
    // buildSystemPrompt() 테스트
    // ─────────────────────────────────────────────────────────
    @Nested
    @DisplayName("buildSystemPrompt()")
    class BuildSystemPromptTests {

        private ChatService chatService;

        @BeforeEach
        void setUp() {
            // buildSystemPrompt()는 외부 의존성이 없으므로 Mock 없이 직접 생성
            chatService = new ChatService(
                    mockChatClientBuilder(),
                    mockEmbeddingModel(),
                    new MarkdownHeaderChunker()
            );
        }

        @Test
        @DisplayName("프롬프트에 FAQ 컨텍스트가 포함된다")
        void containsContext() {
            String prompt = chatService.buildSystemPrompt(SAMPLE_CONTEXT);

            assertThat(prompt).contains(SAMPLE_CONTEXT);
        }

        @Test
        @DisplayName("프롬프트에 FAQ 범위 내 답변 지침이 포함된다")
        void containsAnsweringInstruction() {
            String prompt = chatService.buildSystemPrompt(SAMPLE_CONTEXT);

            // FAQ에 없는 내용은 답하지 말라는 지침이 있어야 함
            assertThat(prompt).containsAnyOf("FAQ", "컨텍스트", "context");
        }

        @Test
        @DisplayName("프롬프트에 퓨샷 예시 또는 CoT 지침이 포함된다")
        void containsFewShotOrCoT() {
            String prompt = chatService.buildSystemPrompt(SAMPLE_CONTEXT);

            // 퓨샷(예시 Q&A) 또는 CoT(단계별 지침) 중 하나는 포함되어야 함
            boolean hasFewShot = prompt.contains("예시") || prompt.contains("Example") || prompt.contains("Q:");
            boolean hasCoT = prompt.contains("단계") || prompt.contains("step") || prompt.contains("1.");

            assertThat(hasFewShot || hasCoT)
                    .as("퓨샷 예시 또는 CoT 지침이 프롬프트에 포함되어야 합니다")
                    .isTrue();
        }

        @Test
        @DisplayName("빈 컨텍스트에도 예외 없이 프롬프트를 반환한다")
        void handlesEmptyContext() {
            assertThatCode(() -> chatService.buildSystemPrompt(""))
                    .doesNotThrowAnyException();

            String prompt = chatService.buildSystemPrompt("");
            assertThat(prompt).isNotBlank();
        }
    }

    // ─────────────────────────────────────────────────────────
    // answerQuestion() — ChunkingStrategy 연동 테스트
    // ─────────────────────────────────────────────────────────
    @Nested
    @DisplayName("answerQuestion() - ChunkingStrategy 연동")
    class AnswerQuestionChunkingTests {

        @Test
        @DisplayName("ChunkingStrategy.split()이 호출된다")
        void chunkingStrategyIsCalled(@TempDir java.nio.file.Path tempDir) throws Exception {
            // given: 임시 FAQ 파일 생성
            java.nio.file.Path faqFile = tempDir.resolve("faq.md");
            java.nio.file.Files.writeString(faqFile, SAMPLE_CONTEXT);

            var spyStrategy = new SpyChunkingStrategy(new MarkdownHeaderChunker());
            var chatService = new ChatService(
                    mockChatClientBuilder(),
                    mockEmbeddingModel(),
                    spyStrategy
            );
            // @Value 필드를 리플렉션으로 주입
            var field = ChatService.class.getDeclaredField("faqFilePath");
            field.setAccessible(true);
            field.set(chatService, faqFile.toString());

            // when
            try {
                chatService.answerQuestion("배송은 얼마나 걸리나요?");
            } catch (Exception ignored) {
                // LLM 호출 실패는 무시 — split() 호출 여부만 검증
            }

            // then
            assertThat(spyStrategy.splitCallCount).isGreaterThan(0);
        }

        @Test
        @DisplayName("MarkdownHeaderChunker와 TokenWindowChunker 모두 주입 가능하다")
        void acceptsDifferentChunkingStrategies() {
            assertThatCode(() -> new ChatService(
                    mockChatClientBuilder(),
                    mockEmbeddingModel(),
                    new MarkdownHeaderChunker()
            )).doesNotThrowAnyException();

            assertThatCode(() -> new ChatService(
                    mockChatClientBuilder(),
                    mockEmbeddingModel(),
                    new TokenWindowChunker(300, 50)
            )).doesNotThrowAnyException();
        }
    }

    // ─────────────────────────────────────────────────────────
    // 테스트 헬퍼
    // ─────────────────────────────────────────────────────────

    /** split() 호출 횟수를 기록하는 Spy */
    static class SpyChunkingStrategy implements ChunkingStrategy {
        private final ChunkingStrategy delegate;
        int splitCallCount = 0;

        SpyChunkingStrategy(ChunkingStrategy delegate) {
            this.delegate = delegate;
        }

        @Override
        public java.util.List<String> split(String content) {
            splitCallCount++;
            return delegate.split(content);
        }
    }

    private static org.springframework.ai.chat.client.ChatClient.Builder mockChatClientBuilder() {
        return org.mockito.Mockito.mock(
                org.springframework.ai.chat.client.ChatClient.Builder.class,
                org.mockito.Mockito.RETURNS_DEEP_STUBS
        );
    }

    private static org.springframework.ai.embedding.EmbeddingModel mockEmbeddingModel() {
        return org.mockito.Mockito.mock(org.springframework.ai.embedding.EmbeddingModel.class);
    }
}
