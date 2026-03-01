package com.jaeyeonling.week02;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import com.jaeyeonling.week01.InMemoryVectorStore;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 1주차에서 개선된 채팅 서비스.
 *
 * 1주차 대비 개선사항:
 * - 교체 가능한 ChunkingStrategy를 받습니다 (하드코딩된 ### 분할 대신)
 * - 퓨샷 및/또는 사고의 사슬 기법을 사용한 개선된 프롬프트
 * - 평가가 쉽도록 답변 문자열만 반환
 *
 * 핵심 통찰: 청킹과 프롬프팅 모두 답변 품질에 영향을 미치며,
 * 각 변경의 효과를 독립적으로 측정할 수 있습니다.
 */
@Service
public class ChatService {

    private final ChatClient chatClient;
    private final EmbeddingModel embeddingModel;
    private final ChunkingStrategy chunkingStrategy;

    @Value("${faq.file-path:../data/faq.md}")
    private String faqFilePath;

    public ChatService(
            ChatClient.Builder chatClientBuilder,
            EmbeddingModel embeddingModel,
            ChunkingStrategy chunkingStrategy
    ) {
        this.chatClient = chatClientBuilder.build();
        this.embeddingModel = embeddingModel;
        this.chunkingStrategy = chunkingStrategy;
    }

    /**
     * FAQ 문서를 사용해 사용자의 질문에 답합니다.
     *
     * @param question 사용자의 자연어 질문
     * @return 답변 텍스트
     */
    public String answerQuestion(String question) {
        // 1. FAQ 문서 로드 및 청킹
        String content;
        try {
            content = Files.readString(Path.of(faqFilePath));
        } catch (Exception e) {
            throw new RuntimeException("FAQ 파일을 읽을 수 없습니다: " + faqFilePath, e);
        }
        List<String> chunks = chunkingStrategy.split(content);

        // 2. 청크 임베딩 후 관련 청크 검색
        InMemoryVectorStore vectorStore = new InMemoryVectorStore();
        vectorStore.addAll(chunks, embeddingModel);
        float[] queryVector = embeddingModel.embed(question);
        String context = String.join("\n\n", vectorStore.search(queryVector, 3));

        // 3. 개선된 프롬프트로 LLM 호출
        String systemPrompt = buildSystemPrompt(context);
        return chatClient.prompt()
                .system(systemPrompt)
                .user(question)
                .call()
                .content();
    }

    /**
     * 컨텍스트와 개선 기법이 포함된 시스템 프롬프트를 구성합니다.
     *
     * @param context 합쳐진 관련 FAQ 청크들
     * @return 시스템 프롬프트 문자열
     */
    String buildSystemPrompt(String context) {
        return """
                당신은 초록 코퍼레이션의 FAQ 도우미입니다.
                반드시 아래 FAQ 컨텍스트만 참고하여 답변하세요.
                FAQ에 없는 내용은 "해당 내용은 FAQ에서 찾을 수 없습니다."라고 답하세요.

                좋은 답변 예시:
                Q: 배송은 얼마나 걸리나요?
                A: 표준 배송은 영업일 기준 3-5일입니다. 더 빠른 배송을 원하시면 익스프레스 배송(3,000원)으로 익일 배송이 가능합니다.

                Q: 반품은 언제까지 가능한가요?
                A: 배송 후 30일 이내에 반품 가능합니다. 단, 반품 배송비 2,500원이 환불 금액에서 공제됩니다.

                단계별로 생각하세요:
                1. 컨텍스트에서 관련 섹션 찾기
                2. 구체적인 사실 추출 (숫자, 가격, 기간)
                3. 명확하고 간결한 답변 작성

                FAQ 컨텍스트:
                """ + context;
    }
}
