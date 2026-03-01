package com.jaeyeonling.week01;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/**
 * InMemoryVectorStore 단위 테스트.
 * OpenAI API가 필요하지 않습니다 — 순수 로직을 테스트합니다.
 */
class InMemoryVectorStoreTest {

    // ───────────────────────────────────────────
    // Mock EmbeddingModel: 텍스트별로 고정 벡터를 반환
    // ───────────────────────────────────────────

    /**
     * 텍스트 내용에 따라 고정된 벡터를 반환하는 Mock.
     * OpenAI API 없이 addAll/search 로직만 테스트할 수 있습니다.
     *
     * "배송" → {1.0, 0.0, 0.0}
     * "환불" → {0.0, 1.0, 0.0}
     * "결제" → {0.0, 0.0, 1.0}
     * 그 외  → {0.5, 0.5, 0.0}
     */
    private static final EmbeddingModel MOCK_EMBEDDING_MODEL = new EmbeddingModel() {
        @Override
        public EmbeddingResponse call(EmbeddingRequest request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public float[] embed(Document document) {
            return embed(document.getText());
        }

        @Override
        public float[] embed(String text) {
            if (text.contains("배송")) return new float[]{1.0f, 0.0f, 0.0f};
            if (text.contains("환불")) return new float[]{0.0f, 1.0f, 0.0f};
            if (text.contains("결제")) return new float[]{0.0f, 0.0f, 1.0f};
            return new float[]{0.5f, 0.5f, 0.0f};
        }
    };

    private InMemoryVectorStore vectorStore;

    @BeforeEach
    void setUp() {
        vectorStore = new InMemoryVectorStore();
    }

    // ───────────────────────────────────────────
    // cosineSimilarity() 테스트
    // ───────────────────────────────────────────

    @Test
    @DisplayName("동일한 벡터의 코사인 유사도는 1.0이다")
    void identicalVectorsHaveSimilarityOne() {
        float[] a = {1.0f, 2.0f, 3.0f};
        assertThat(InMemoryVectorStore.cosineSimilarity(a, a)).isCloseTo(1.0, within(0.001));
    }

    @Test
    @DisplayName("직교 벡터의 코사인 유사도는 0.0이다")
    void orthogonalVectorsHaveSimilarityZero() {
        float[] a = {1.0f, 0.0f};
        float[] b = {0.0f, 1.0f};
        assertThat(InMemoryVectorStore.cosineSimilarity(a, b)).isCloseTo(0.0, within(0.001));
    }

    @Test
    @DisplayName("반대 방향 벡터의 코사인 유사도는 -1.0이다")
    void oppositeVectorsHaveSimilarityNegativeOne() {
        float[] a = {1.0f, 2.0f, 3.0f};
        float[] b = {-1.0f, -2.0f, -3.0f};
        assertThat(InMemoryVectorStore.cosineSimilarity(a, b)).isCloseTo(-1.0, within(0.001));
    }

    @Test
    @DisplayName("유사한 벡터가 유사하지 않은 벡터보다 높은 유사도를 가진다")
    void similarVectorsRankHigher() {
        float[] query = {1.0f, 1.0f, 0.0f};
        float[] similar = {0.9f, 1.1f, 0.1f};
        float[] dissimilar = {0.0f, 0.0f, 1.0f};

        double simScore = InMemoryVectorStore.cosineSimilarity(query, similar);
        double dissimScore = InMemoryVectorStore.cosineSimilarity(query, dissimilar);

        assertThat(simScore).isGreaterThan(dissimScore);
    }

    // ───────────────────────────────────────────
    // addAll() 테스트
    // ───────────────────────────────────────────

    @Test
    @DisplayName("addAll 호출 후 저장된 청크 수가 증가한다")
    void addAll_increasesSizeByNumberOfTexts() {
        // given
        List<String> texts = List.of("배송 정책 안내", "환불 정책 안내", "결제 수단 안내");

        // when
        vectorStore.addAll(texts, MOCK_EMBEDDING_MODEL);

        // then
        assertThat(vectorStore.size()).isEqualTo(3);
    }

    @Test
    @DisplayName("빈 리스트를 addAll하면 size는 0이다")
    void addAll_withEmptyList_sizeRemainsZero() {
        // when
        vectorStore.addAll(List.of(), MOCK_EMBEDDING_MODEL);

        // then
        assertThat(vectorStore.size()).isEqualTo(0);
    }

    // ───────────────────────────────────────────
    // search() 테스트
    // ───────────────────────────────────────────

    @Test
    @DisplayName("쿼리 벡터와 가장 유사한 청크가 첫 번째로 반환된다")
    void search_returnsMostSimilarChunkFirst() {
        // given: 배송/환불/결제 청크를 저장
        vectorStore.addAll(List.of("배송 정책 안내", "환불 정책 안내", "결제 수단 안내"), MOCK_EMBEDDING_MODEL);

        // when: "환불"과 동일한 방향의 벡터로 검색
        float[] queryVector = {0.0f, 1.0f, 0.0f}; // 환불 벡터와 동일
        List<String> results = vectorStore.search(queryVector, 1);

        // then: 환불 청크가 1위
        assertThat(results).hasSize(1);
        assertThat(results.get(0)).contains("환불");
    }

    @Test
    @DisplayName("topK만큼만 결과를 반환한다")
    void search_returnsOnlyTopKResults() {
        // given
        vectorStore.addAll(List.of("배송 정책 안내", "환불 정책 안내", "결제 수단 안내"), MOCK_EMBEDDING_MODEL);

        // when
        float[] queryVector = {1.0f, 0.0f, 0.0f};
        List<String> results = vectorStore.search(queryVector, 2);

        // then
        assertThat(results).hasSize(2);
    }

    @Test
    @DisplayName("저장된 청크가 topK보다 적으면 전체를 반환한다")
    void search_returnsAllIfFewerThanTopK() {
        // given: 2개만 저장
        vectorStore.addAll(List.of("배송 정책 안내", "환불 정책 안내"), MOCK_EMBEDDING_MODEL);

        // when: topK=5 요청
        float[] queryVector = {1.0f, 0.0f, 0.0f};
        List<String> results = vectorStore.search(queryVector, 5);

        // then: 2개만 반환
        assertThat(results).hasSize(2);
    }
}
