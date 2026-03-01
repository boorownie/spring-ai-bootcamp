package com.jaeyeonling.week03;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

/**
 * IngestionService 단위 테스트.
 *
 * VectorStore를 Mock으로 대체하여 Qdrant 없이
 * ETL 파이프라인 로직만 검증합니다.
 */
class IngestionServiceTest {

    private VectorStore vectorStore;
    private IngestionService ingestionService;

    @BeforeEach
    void setUp() {
        vectorStore = mock(VectorStore.class);
        ingestionService = new IngestionService(vectorStore);
    }

    // ─────────────────────────────────────────────────────────
    // 정상 인제스트
    // ─────────────────────────────────────────────────────────
    @Nested
    @DisplayName("정상 인제스트")
    class NormalIngestTests {

        @Test
        @DisplayName("텍스트 파일을 인제스트하면 청크 수를 반환한다")
        void ingestTextFileReturnsChunkCount() throws Exception {
            // given
            MockMultipartFile file = new MockMultipartFile(
                    "file", "faq.txt", MediaType.TEXT_PLAIN_VALUE,
                    """
                    ### 반품 정책이 어떻게 되나요?
                    구매 후 30일 이내에 어떤 상품이든 전액 환불로 반품할 수 있습니다.

                    ### 배송은 얼마나 걸리나요?
                    표준 배송은 영업일 기준 3-5일입니다.
                    """.getBytes()
            );

            // when
            int chunkCount = ingestionService.ingest(file);

            // then
            assertThat(chunkCount).isGreaterThan(0);
        }

        @Test
        @DisplayName("인제스트 시 VectorStore.add()가 호출된다")
        void vectorStoreAddIsCalled() throws Exception {
            // given
            MockMultipartFile file = new MockMultipartFile(
                    "file", "faq.txt", MediaType.TEXT_PLAIN_VALUE,
                    "### 배송 정책\n표준 배송은 3-5일입니다.".getBytes()
            );

            // when
            ingestionService.ingest(file);

            // then
            verify(vectorStore, atLeastOnce()).add(anyList());
        }

        @Test
        @DisplayName("청크에 source 메타데이터가 파일명으로 설정된다")
        void chunksHaveSourceMetadata() throws Exception {
            // given
            String filename = "product-manual.txt";
            MockMultipartFile file = new MockMultipartFile(
                    "file", filename, MediaType.TEXT_PLAIN_VALUE,
                    "### 보증 정책\n전자제품 보증 기간은 24개월입니다.".getBytes()
            );

            // VectorStore.add()에 전달된 documents를 캡처
            var captor = org.mockito.ArgumentCaptor.forClass(List.class);

            // when
            ingestionService.ingest(file);

            // then
            verify(vectorStore).add(captor.capture());
            List<?> docs = captor.getValue();
            assertThat(docs).isNotEmpty();

            var doc = (org.springframework.ai.document.Document) docs.get(0);
            assertThat(doc.getMetadata()).containsEntry("source", filename);
        }

        @Test
        @DisplayName("반환된 청크 수와 실제로 저장된 문서 수가 일치한다")
        void chunkCountMatchesStoredDocuments() throws Exception {
            // given
            MockMultipartFile file = new MockMultipartFile(
                    "file", "faq.txt", MediaType.TEXT_PLAIN_VALUE,
                    """
                    ### 반품 정책
                    30일 이내 반품 가능합니다.

                    ### 배송 정책
                    3-5일 소요됩니다.
                    """.getBytes()
            );

            var captor = org.mockito.ArgumentCaptor.forClass(List.class);

            // when
            int chunkCount = ingestionService.ingest(file);

            // then
            verify(vectorStore).add(captor.capture());
            assertThat(chunkCount).isEqualTo(captor.getValue().size());
        }
    }

    // ─────────────────────────────────────────────────────────
    // IngestController 검증
    // ─────────────────────────────────────────────────────────
    @Nested
    @DisplayName("IngestController")
    class IngestControllerTests {

        private IngestController ingestController;

        @BeforeEach
        void setUp() {
            ingestController = new IngestController(ingestionService);
        }

        @Test
        @DisplayName("정상 파일 업로드 시 200과 IngestResponse를 반환한다")
        void validFileReturns200() throws Exception {
            // given
            MockMultipartFile file = new MockMultipartFile(
                    "file", "faq.txt", MediaType.TEXT_PLAIN_VALUE,
                    "### 배송 정책\n3-5일 소요됩니다.".getBytes()
            );

            // when
            var response = ingestController.ingest(file);

            // then
            assertThat(response.getStatusCode().value()).isEqualTo(200);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().filename()).isEqualTo("faq.txt");
            assertThat(response.getBody().chunks()).isGreaterThanOrEqualTo(0);
            assertThat(response.getBody().message()).isNotBlank();
        }

        @Test
        @DisplayName("빈 파일 업로드 시 400을 반환한다")
        void emptyFileReturns400() {
            // given
            MockMultipartFile emptyFile = new MockMultipartFile(
                    "file", "empty.txt", MediaType.TEXT_PLAIN_VALUE, new byte[0]
            );

            // when
            var response = ingestController.ingest(emptyFile);

            // then
            assertThat(response.getStatusCode().value()).isEqualTo(400);
        }
    }
}
