package com.jaeyeonling.week02;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.evaluation.EvaluationRequest;
import org.springframework.ai.evaluation.EvaluationResponse;
import org.springframework.ai.chat.evaluation.RelevancyEvaluator;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * 테스트 질문 세트를 대상으로 챗봇을 자동 평가합니다.
 *
 * test_questions.json에서 질문을 로드하고, 각 질문을 챗봇에 전송하고,
 * Spring AI의 RelevancyEvaluator를 사용해 관련성을 평가하고,
 * 요약 보고서를 출력합니다.
 *
 * 이것이 AI 엔지니어링을 체계적으로 만드는 피드백 루프입니다:
 *   [변경 적용] → [평가 실행] → [실패 내용 읽기] → [변경 적용] → ...
 */
@Component
public class EvaluationRunner {

    private static final Logger log = LoggerFactory.getLogger(EvaluationRunner.class);

    private final ChatService chatService;
    private final RelevancyEvaluator evaluator;
    private final ObjectMapper objectMapper;

    public EvaluationRunner(ChatService chatService, ChatClient.Builder chatClientBuilder) {
        this.chatService = chatService;
        this.objectMapper = new ObjectMapper();

        // RelevancyEvaluator는 LLM을 통해 답변 품질을 판단하기 위해 ChatClient를 사용합니다.
        // 질문, 예상 답변, 실제 답변을 LLM에 보내 관련성을 점수화합니다.
        this.evaluator = createEvaluator(chatClientBuilder);
    }

    /**
     * RelevancyEvaluator를 생성합니다.
     * 테스트에서 오버라이드하여 Mock으로 교체할 수 있습니다.
     */
    protected RelevancyEvaluator createEvaluator(ChatClient.Builder chatClientBuilder) {
        return new RelevancyEvaluator(chatClientBuilder);
    }

    /**
     * JSON 파일에서 테스트 질문을 로드합니다.
     *
     * @param filePath test_questions.json 경로
     * @return 예상 답변이 포함된 테스트 질문 목록
     */
    public List<TestQuestion> loadTestQuestions(String filePath) throws IOException {
        return objectMapper.readValue(new File(filePath), new TypeReference<List<TestQuestion>>() {});
    }

    /**
     * 모든 테스트 질문에 대해 평가를 실행하고 보고서를 출력합니다.
     *
     * @param testQuestions 평가할 질문들
     */
    public EvaluationReport runEvaluation(List<TestQuestion> testQuestions) {
        int passed = 0;
        int failed = 0;
        int total = testQuestions.size();
        List<FailedQuestion> failures = new java.util.ArrayList<>();

        log.info("평가 시작 — 총 {}개 질문", total);

        for (int i = 0; i < testQuestions.size(); i++) {
            TestQuestion tq = testQuestions.get(i);
            log.info("[{}/{}] 질문 처리 중: {}", i + 1, total, tq.question());

            String actualAnswer = chatService.answerQuestion(tq.question());

            EvaluationRequest request = new EvaluationRequest(
                    tq.question(),
                    List.of(new Document(tq.expectedAnswer())),
                    actualAnswer
            );
            EvaluationResponse response = evaluator.evaluate(request);

            if (response.isPass()) {
                passed++;
                log.info("[{}/{}] ✅ 통과", i + 1, total);
            } else {
                failed++;
                log.info("[{}/{}] ❌ 실패 — 피드백: {}", i + 1, total, response.getFeedback());
                failures.add(new FailedQuestion(
                        tq.question(),
                        tq.expectedAnswer(),
                        actualAnswer,
                        response.getFeedback()
                ));
            }
        }

        double accuracy = total == 0 ? 0.0 : (double) passed / total * 100.0;
        log.info("평가 완료 — 통과: {}/{} (정확도: {:.1f}%)", passed, total, accuracy);
        return new EvaluationReport(total, passed, failed, accuracy, failures);
    }

    /**
     * 형식화된 평가 보고서를 콘솔에 출력합니다.
     */
    public void printReport(EvaluationReport report) {
        System.out.println("\n=== 평가 보고서 ===");
        System.out.printf("총계: %d | 통과: %d | 실패: %d | 정확도: %.1f%%%n",
                report.total(), report.passed(), report.failed(), report.accuracy());

        if (!report.failures().isEmpty()) {
            System.out.println("\n실패:");
            for (FailedQuestion f : report.failures()) {
                System.out.printf("  Q: \"%s\"%n", f.question());
                System.out.printf("  예상: \"%s\"%n", f.expectedAnswer());
                System.out.printf("  실제: \"%s\"%n", f.actualAnswer());
                System.out.printf("  피드백: %s%n%n", f.feedback());
            }
        }
    }

    /**
     * 예상 답변이 포함된 단일 테스트 질문.
     */
    public record TestQuestion(
            String question,
            @JsonProperty("expected_answer") String expectedAnswer
    ) {}

    /**
     * 평가 실행의 요약.
     */
    public record EvaluationReport(
            int total,
            int passed,
            int failed,
            double accuracy,
            List<FailedQuestion> failures
    ) {}

    /**
     * 단일 평가 실패의 세부 정보.
     */
    public record FailedQuestion(
            String question,
            String expectedAnswer,
            String actualAnswer,
            String feedback
    ) {}
}
