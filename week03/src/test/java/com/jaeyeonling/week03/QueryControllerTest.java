package com.jaeyeonling.week03;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Week 03 미션의 인수 테스트.
 *
 * - 단위 테스트: Mock 기반, Qdrant/OpenAI 불필요
 * - 통합 테스트: @SpringBootTest, Qdrant + OpenAI 필요
 *
 * 실행: ./gradlew :week03:test
 */
class QueryControllerTest {

    // ─────────────────────────────────────────────────────────
    // 단위 테스트 — Mock 기반, 외부 의존성 없음
    // ─────────────────────────────────────────────────────────
    @Nested
    @DisplayName("단위 테스트")
    class UnitTests {

        private QueryController queryController;

        @BeforeEach
        void setUp() {
            VectorStore vectorStore = mock(VectorStore.class);
            ChatClient.Builder chatClientBuilder = mock(ChatClient.Builder.class, RETURNS_DEEP_STUBS);

            // Usage → Metadata → ChatResponse Mock 설정
            Usage mockUsage = mock(Usage.class);
            when(mockUsage.getPromptTokens()).thenReturn(100);
            when(mockUsage.getCompletionTokens()).thenReturn(50);
            when(mockUsage.getTotalTokens()).thenReturn(150);

            ChatResponseMetadata mockMetadata = mock(ChatResponseMetadata.class);
            when(mockMetadata.getUsage()).thenReturn(mockUsage);

            AssistantMessage mockOutput = mock(AssistantMessage.class);
            when(mockOutput.getText()).thenReturn("30일 이내에 반품 가능합니다.");

            Generation mockResult = mock(Generation.class);
            when(mockResult.getOutput()).thenReturn(mockOutput);

            ChatResponse mockChatResponse = mock(ChatResponse.class);
            when(mockChatResponse.getResult()).thenReturn(mockResult);
            when(mockChatResponse.getMetadata()).thenReturn(mockMetadata);

            when(chatClientBuilder.defaultSystem(anyString())).thenReturn(chatClientBuilder);
            when(chatClientBuilder.build()
                    .prompt().system(anyString()).user(anyString()).call().chatResponse()
            ).thenReturn(mockChatResponse);

            when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(
                    new Document("30일 이내에 반품 가능합니다.", Map.of("source", "faq.txt"))
            ));

            queryController = new QueryController(chatClientBuilder, vectorStore);
        }

        @Test
        @DisplayName("빈 질문이면 400을 반환한다")
        void blankQuestionReturns400() {
            assertThat(queryController.query(new QueryController.QueryRequest(""))
                    .getStatusCode().value()).isEqualTo(400);
            assertThat(queryController.query(new QueryController.QueryRequest("   "))
                    .getStatusCode().value()).isEqualTo(400);
            assertThat(queryController.query(new QueryController.QueryRequest(null))
                    .getStatusCode().value()).isEqualTo(400);
        }

        @Test
        @DisplayName("정상 질문이면 answer, sources, tokenUsage를 반환한다")
        void validQueryReturnsFullResponse() {
            var response = queryController.query(
                    new QueryController.QueryRequest("반품 정책이 어떻게 되나요?"));

            assertThat(response.getStatusCode().value()).isEqualTo(200);
            var body = response.getBody();
            assertThat(body.answer()).isNotBlank();
            assertThat(body.sources()).contains("faq.txt");
            assertThat(body.tokenUsage().totalTokens()).isGreaterThan(0);
        }
    }

    // ─────────────────────────────────────────────────────────
    // 통합 테스트 — Qdrant + OpenAI 필요
    // ─────────────────────────────────────────────────────────
    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    @DisplayName("통합 테스트")
    class IntegrationTests {

        @Autowired
        private MockMvc mockMvc;

        @Test
        @Order(1)
        @DisplayName("POST /api/ingest가 파일을 받아 청크 수를 반환한다")
        void ingestEndpointAcceptsFile() throws Exception {
            MockMultipartFile faqFile = new MockMultipartFile(
                "file",
                "test-faq.txt",
                MediaType.TEXT_PLAIN_VALUE,
                """
                ### 반품 정책이 어떻게 되나요?
                구매 후 30일 이내에 어떤 상품이든 전액 환불로 반품할 수 있습니다.
                상품은 원본 포장 상태이고 미사용 상태여야 합니다.

                ### 어떤 결제 방법을 지원하나요?
                초록 코퍼레이션은 신용카드(KB국민, 신한, 삼성), 카카오페이, 네이버페이, 무통장입금을 지원합니다.

                ### 배송은 얼마나 걸리나요?
                표준 배송은 영업일 기준 5-7일입니다. 익스프레스 배송은 1-2일입니다.

                ### 해외 배송이 가능한가요?
                네, 50개국 이상으로 배송합니다. 해외 배송은 10-14일이 소요됩니다.

                ### 고객 지원에 어떻게 연락하나요?
                support@cholog-corp.co.kr로 이메일을 보내시거나 1588-1234로 전화하세요.
                """.getBytes()
            );

            mockMvc.perform(multipart("/api/ingest").file(faqFile))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filename").value("test-faq.txt"))
                .andExpect(jsonPath("$.chunks").isNumber())
                .andExpect(jsonPath("$.message").isNotEmpty());
        }

        @Test
        @Order(2)
        @DisplayName("POST /api/query가 소스와 함께 관련 답변을 반환한다")
        void queryReturnsRelevantAnswer() throws Exception {
            mockMvc.perform(post("/api/query")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"question": "반품 정책이 어떻게 되나요?"}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").isNotEmpty())
                .andExpect(jsonPath("$.sources").isArray())
                .andExpect(jsonPath("$.tokenUsage").exists())
                .andExpect(jsonPath("$.tokenUsage.totalTokens").isNumber());
        }

        @Test
        @Order(3)
        @DisplayName("답변에 30일 언급이 포함된다 (FAQ 내용에서)")
        void answerContainsRelevantContent() throws Exception {
            mockMvc.perform(post("/api/query")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"question": "상품을 반품할 수 있는 기간은 며칠인가요?"}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value(
                    org.hamcrest.Matchers.containsStringIgnoringCase("30")
                ));
        }

        @Test
        @Order(4)
        @DisplayName("빈 질문은 400을 반환한다")
        void blankQuestionReturnsBadRequest() throws Exception {
            mockMvc.perform(post("/api/query")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"question": ""}
                        """))
                .andExpect(status().isBadRequest());
        }

        @Test
        @Order(5)
        @DisplayName("빈 파일 업로드는 400을 반환한다")
        void emptyFileReturnsBadRequest() throws Exception {
            MockMultipartFile emptyFile = new MockMultipartFile(
                "file", "empty.txt", MediaType.TEXT_PLAIN_VALUE, new byte[0]
            );

            mockMvc.perform(multipart("/api/ingest").file(emptyFile))
                .andExpect(status().isBadRequest());
        }
    }
}

