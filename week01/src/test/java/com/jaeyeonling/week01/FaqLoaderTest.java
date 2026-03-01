package com.jaeyeonling.week01;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * FaqLoader 단위 테스트.
 * OpenAI API가 필요하지 않습니다.
 */
class FaqLoaderTest {

    private final FaqLoader faqLoader = new FaqLoader();

    // ───────────────────────────────────────────
    // loadDocument() 테스트
    // ───────────────────────────────────────────

    @Test
    @DisplayName("정상 파일 경로를 전달하면 파일 내용이 문자열로 반환된다")
    void loadDocument_returnsFileContent(@TempDir Path tempDir) throws IOException {
        // given
        Path file = tempDir.resolve("faq.md");
        String expected = "### 배송은 얼마나 걸리나요?\n표준 배송은 영업일 기준 3-5일입니다.";
        Files.writeString(file, expected);

        // when
        String result = faqLoader.loadDocument(file.toString());

        // then
        assertThat(result).isEqualTo(expected);
    }

    @Test
    @DisplayName("존재하지 않는 파일 경로를 전달하면 예외가 발생한다")
    void loadDocument_throwsExceptionForMissingFile() {
        // given
        String nonExistentPath = "/tmp/does_not_exist_faq.md";

        // when & then
        assertThatThrownBy(() -> faqLoader.loadDocument(nonExistentPath))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("빈 파일을 전달하면 빈 문자열이 반환된다")
    void loadDocument_returnsEmptyStringForEmptyFile(@TempDir Path tempDir) throws IOException {
        // given
        Path emptyFile = tempDir.resolve("empty.md");
        Files.writeString(emptyFile, "");

        // when
        String result = faqLoader.loadDocument(emptyFile.toString());

        // then
        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("splitIntoChunks가 FAQ 내용에서 비어있지 않은 청크를 생성한다")
    void splitProducesNonEmptyChunks() {
        String content = """
            ## 배송
            
            ### 배송은 얼마나 걸리나요?
            표준 배송은 영업일 기준 3-5일이 소요됩니다.
            
            ### 해외 배송이 가능한가요?
            현재 국내 배송만 가능합니다.
            
            ## 반품
            
            ### 반품 정책이 어떻게 되나요?
            30일 이내에 어떤 상품이든 반품할 수 있습니다.
            """;

        List<String> chunks = faqLoader.splitIntoChunks(content);

        assertThat(chunks)
            .isNotEmpty()
            .allSatisfy(chunk -> assertThat(chunk).isNotBlank());
    }

    @Test
    @DisplayName("각 청크에 질문과 답변이 포함된다")
    void eachChunkContainsQuestionAndAnswer() {
        String content = """
            ### 배송은 얼마나 걸리나요?
            표준 배송은 영업일 기준 3-5일이 소요됩니다.
            
            ### 반품 정책이 어떻게 되나요?
            30일 이내에 어떤 상품이든 반품할 수 있습니다.
            """;

        List<String> chunks = faqLoader.splitIntoChunks(content);

        assertThat(chunks).hasSizeGreaterThanOrEqualTo(2);
        assertThat(chunks.get(0)).containsIgnoringCase("배송");
    }
}
