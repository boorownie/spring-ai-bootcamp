package com.jaeyeonling.week02;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.evaluation.EvaluationResponse;
import org.springframework.ai.chat.evaluation.RelevancyEvaluator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * EvaluationRunner 단위 테스트.
 *
 * ChatService와 RelevancyEvaluator를 Mock으로 대체하여
 * OpenAI API 없이 EvaluationRunner의 로직만 검증합니다.
 */
class EvaluationRunnerTest {

    private ChatService chatService;
    private RelevancyEvaluator mockEvaluator;
    private EvaluationRunner evaluationRunner;

    @BeforeEach
    void setUp() {
        chatService = mock(ChatService.class);
        mockEvaluator = mock(RelevancyEvaluator.class);

        ChatClient.Builder mockBuilder = mock(ChatClient.Builder.class, RETURNS_DEEP_STUBS);

        // createEvaluator()를 오버라이드하여 Mock RelevancyEvaluator 주입
        evaluationRunner = new EvaluationRunner(chatService, mockBuilder) {
            @Override
            protected RelevancyEvaluator createEvaluator(ChatClient.Builder builder) {
                return mockEvaluator;
            }
        };
    }

    // ─────────────────────────────────────────────────────────
    // loadTestQuestions() 테스트
    // ─────────────────────────────────────────────────────────
    @Nested
    @DisplayName("loadTestQuestions()")
    class LoadTestQuestionsTests {

        @Test
        @DisplayName("올바른 JSON 파일에서 질문 목록을 로드한다")
        void loadsQuestionsFromValidJson(@TempDir Path tempDir) throws IOException {
            // given
            Path jsonFile = tempDir.resolve("test_questions.json");
            Files.writeString(jsonFile, """
                    [
                      {"question": "배송은 얼마나 걸리나요?", "expected_answer": "3-5 영업일"},
                      {"question": "반품 기간은?", "expected_answer": "30일 이내"},
                      {"question": "해외 배송이 되나요?", "expected_answer": "현재 불가합니다."}
                    ]
                    """);

            // when
            List<EvaluationRunner.TestQuestion> questions =
                    evaluationRunner.loadTestQuestions(jsonFile.toString());

            // then
            assertThat(questions).hasSize(3);
            assertThat(questions.get(0).question()).isEqualTo("배송은 얼마나 걸리나요?");
            assertThat(questions.get(0).expectedAnswer()).isEqualTo("3-5 영업일");
            assertThat(questions.get(1).question()).isEqualTo("반품 기간은?");
            assertThat(questions.get(2).expectedAnswer()).isEqualTo("현재 불가합니다.");
        }

        @Test
        @DisplayName("빈 JSON 배열이면 빈 목록을 반환한다")
        void returnsEmptyListForEmptyJsonArray(@TempDir Path tempDir) throws IOException {
            // given
            Path jsonFile = tempDir.resolve("empty.json");
            Files.writeString(jsonFile, "[]");

            // when
            List<EvaluationRunner.TestQuestion> questions =
                    evaluationRunner.loadTestQuestions(jsonFile.toString());

            // then
            assertThat(questions).isEmpty();
        }

        @Test
        @DisplayName("존재하지 않는 파일이면 예외가 발생한다")
        void throwsExceptionForMissingFile() {
            assertThatThrownBy(() ->
                    evaluationRunner.loadTestQuestions("/nonexistent/path/questions.json")
            ).isInstanceOf(IOException.class);
        }
    }

    // ─────────────────────────────────────────────────────────
    // runEvaluation() 테스트
    // ─────────────────────────────────────────────────────────
    @Nested
    @DisplayName("runEvaluation()")
    class RunEvaluationTests {

        private static EvaluationResponse pass() {
            return new EvaluationResponse(true, "관련 있음", Map.of());
        }

        private static EvaluationResponse fail() {
            return new EvaluationResponse(false, "관련 없음", Map.of());
        }

        @Test
        @DisplayName("모든 질문이 통과하면 정확도 100%를 반환한다")
        void returns100PercentWhenAllPass() {
            // given
            var questions = List.of(
                    new EvaluationRunner.TestQuestion("질문1", "예상1"),
                    new EvaluationRunner.TestQuestion("질문2", "예상2")
            );
            when(chatService.answerQuestion(any())).thenReturn("실제 답변");
            when(mockEvaluator.evaluate(any())).thenReturn(pass());

            // when
            EvaluationRunner.EvaluationReport report = evaluationRunner.runEvaluation(questions);

            // then
            assertThat(report.total()).isEqualTo(2);
            assertThat(report.passed()).isEqualTo(2);
            assertThat(report.failed()).isEqualTo(0);
            assertThat(report.accuracy()).isEqualTo(100.0);
            assertThat(report.failures()).isEmpty();
        }

        @Test
        @DisplayName("모든 질문이 실패하면 정확도 0%를 반환한다")
        void returns0PercentWhenAllFail() {
            // given
            var questions = List.of(
                    new EvaluationRunner.TestQuestion("질문1", "예상1"),
                    new EvaluationRunner.TestQuestion("질문2", "예상2")
            );
            when(chatService.answerQuestion(any())).thenReturn("관련없는 답변");
            when(mockEvaluator.evaluate(any())).thenReturn(fail());

            // when
            EvaluationRunner.EvaluationReport report = evaluationRunner.runEvaluation(questions);

            // then
            assertThat(report.total()).isEqualTo(2);
            assertThat(report.passed()).isEqualTo(0);
            assertThat(report.failed()).isEqualTo(2);
            assertThat(report.accuracy()).isEqualTo(0.0);
            assertThat(report.failures()).hasSize(2);
        }

        @Test
        @DisplayName("일부 통과하면 정확도를 올바르게 계산한다")
        void calculatesPartialAccuracyCorrectly() {
            // given: 3개 중 2개 통과 → 약 66.7%
            var questions = List.of(
                    new EvaluationRunner.TestQuestion("질문1", "예상1"),
                    new EvaluationRunner.TestQuestion("질문2", "예상2"),
                    new EvaluationRunner.TestQuestion("질문3", "예상3")
            );
            when(chatService.answerQuestion(any())).thenReturn("답변");
            when(mockEvaluator.evaluate(any()))
                    .thenReturn(pass())
                    .thenReturn(pass())
                    .thenReturn(fail());

            // when
            EvaluationRunner.EvaluationReport report = evaluationRunner.runEvaluation(questions);

            // then
            assertThat(report.total()).isEqualTo(3);
            assertThat(report.passed()).isEqualTo(2);
            assertThat(report.failed()).isEqualTo(1);
            assertThat(report.accuracy()).isCloseTo(66.7, withinPercentage(1.0));
        }

        @Test
        @DisplayName("실패한 질문의 세부 정보가 report에 포함된다")
        void failureDetailsAreIncludedInReport() {
            // given
            var questions = List.of(
                    new EvaluationRunner.TestQuestion("해외 배송 되나요?", "현재 불가합니다.")
            );
            when(chatService.answerQuestion(any())).thenReturn("표준 및 익스프레스 배송을 제공합니다.");
            when(mockEvaluator.evaluate(any())).thenReturn(fail());

            // when
            EvaluationRunner.EvaluationReport report = evaluationRunner.runEvaluation(questions);

            // then
            assertThat(report.failures()).hasSize(1);
            EvaluationRunner.FailedQuestion failure = report.failures().get(0);
            assertThat(failure.question()).isEqualTo("해외 배송 되나요?");
            assertThat(failure.expectedAnswer()).isEqualTo("현재 불가합니다.");
            assertThat(failure.actualAnswer()).isEqualTo("표준 및 익스프레스 배송을 제공합니다.");
        }

        @Test
        @DisplayName("질문 목록이 비어있으면 정확도 0.0을 반환한다")
        void handlesEmptyQuestionList() {
            // when
            EvaluationRunner.EvaluationReport report = evaluationRunner.runEvaluation(List.of());

            // then
            assertThat(report.total()).isEqualTo(0);
            assertThat(report.passed()).isEqualTo(0);
            assertThat(report.accuracy()).isEqualTo(0.0);
        }
    }

    // ─────────────────────────────────────────────────────────
    // printReport() 테스트
    // ─────────────────────────────────────────────────────────
    @Nested
    @DisplayName("printReport()")
    class PrintReportTests {

        @Test
        @DisplayName("보고서 출력 시 예외가 발생하지 않는다")
        void printsWithoutException() {
            // given
            var report = new EvaluationRunner.EvaluationReport(
                    30, 22, 8, 73.3,
                    List.of(new EvaluationRunner.FailedQuestion(
                            "해외 배송 되나요?",
                            "현재 불가합니다.",
                            "표준 배송을 제공합니다.",
                            "답변이 해외 배송을 다루지 않습니다."
                    ))
            );

            // when / then: 예외 없이 실행되면 통과
            assertThatCode(() -> evaluationRunner.printReport(report))
                    .doesNotThrowAnyException();
        }
    }
}
