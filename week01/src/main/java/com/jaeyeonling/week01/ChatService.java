package com.jaeyeonling.week01;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * FAQ 문서를 사용해 질문에 답하는 핵심 서비스.
 *
 * 여러분이 할 일:
 * 1. FAQ 문서를 로드하고 청크로 분할합니다
 * 2. 각 청크를 벡터로 임베딩합니다
 * 3. 질문이 들어오면 가장 관련 있는 청크를 찾습니다
 * 4. 해당 청크를 컨텍스트로 프롬프트를 구성합니다
 * 5. LLM을 호출하고 토큰 사용량과 함께 답변을 반환합니다
 *
 * 원하는 방식으로 접근할 수 있습니다. 가장 단순한 방법
 * (전체 FAQ를 프롬프트에 넣기)은 지금은 동작하지만
 * 곧 한계에 부딪힐 겁니다. 그때 hints/ 폴더를 확인하세요.
 */
@Service
public class ChatService {

    private final ChatClient chatClient;
    private final EmbeddingModel embeddingModel;
    private final InMemoryVectorStore vectorStore;

    public ChatService(
            ChatClient.Builder chatClientBuilder,
            EmbeddingModel embeddingModel,
            FaqLoader faqLoader,
            InMemoryVectorStore vectorStore,
            @Value("${faq.file-path}") String faqFilePath
    ) {
        this.chatClient = chatClientBuilder.build();
        this.embeddingModel = embeddingModel;
        this.vectorStore = vectorStore;

        // 애플리케이션 시작 시 FAQ를 로드하고 임베딩
        String content = faqLoader.loadDocument(faqFilePath);
        vectorStore.addAll(faqLoader.splitIntoChunks(content), embeddingModel);
    }

    /**
     * FAQ 문서를 사용해 사용자의 질문에 답합니다.
     *
     * @param question 사용자의 자연어 질문
     * @return 답변과 토큰 사용량이 포함된 ChatController.ChatResponse
     */
    public ChatController.ChatResponse answer(String question) {
        // 1. 질문을 벡터로 변환 후 관련 청크 검색
        float[] queryVector = embeddingModel.embed(question);
        String context = String.join("\n\n", vectorStore.search(queryVector, 3));

        // 2. 컨텍스트 + 질문으로 LLM 호출
        var response = chatClient.prompt()
                .system("""
                        당신은 초록 코퍼레이션의 FAQ 도우미입니다.
                        반드시 아래 FAQ 내용만 참고하여 답변하세요.
                        FAQ에 없는 내용은 "해당 내용은 FAQ에서 찾을 수 없습니다."라고 답하세요.
                        
                        FAQ:
                        """ + context)
                .user(question)
                .call()
                .chatResponse();

        // 3. 토큰 사용량 추출
        var usage = response.getMetadata().getUsage();
        return new ChatController.ChatResponse(
                response.getResult().getOutput().getText(),
                new ChatController.TokenUsage(
                        usage.getPromptTokens().intValue(),
                        usage.getCompletionTokens().intValue(),
                        usage.getTotalTokens().intValue()
                )
        );
    }
}
