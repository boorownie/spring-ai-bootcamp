package com.jaeyeonling.week02;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class Week02Application {

    public static void main(String[] args) {
        SpringApplication.run(Week02Application.class, args);
    }

    @Bean
    public CommandLineRunner runEvaluation(
            EvaluationRunner evaluationRunner,
            @Value("${evaluation.test-questions-path}") String testQuestionsPath
    ) {
        return args -> {
            var questions = evaluationRunner.loadTestQuestions(testQuestionsPath);
            var report = evaluationRunner.runEvaluation(questions);
            evaluationRunner.printReport(report);
        };
    }
}
