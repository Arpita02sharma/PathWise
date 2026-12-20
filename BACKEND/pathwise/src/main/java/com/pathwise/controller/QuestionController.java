package com.pathwise.controller;

import com.pathwise.dto.QuestionResponse;
import com.pathwise.entity.Question;
import com.pathwise.service.QuestionService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/questions")
@CrossOrigin(origins = {
        "http://127.0.0.1:5500",
        "http://localhost:5500"
})
public class QuestionController {

    private final QuestionService questionService;

    public QuestionController(QuestionService questionService) {
        this.questionService = questionService;
    }


    // =========================
    // GET ALL QUESTIONS
    // =========================

    @GetMapping
    public List<QuestionResponse> getAllQuestions() {

        return questionService.getAllQuestions()
                .stream()
                .map(this::convertToResponse)
                .toList();
    }


    // =========================
    // GET QUESTION BY ID
    // =========================

    @GetMapping("/{id}")
    public QuestionResponse getQuestionById(
            @PathVariable Integer id) {

        Question question =
                questionService.getQuestionById(id);

        if (question == null) {
            return null;
        }

        return convertToResponse(question);
    }


    // =========================
    // CONVERT ENTITY TO DTO
    // =========================

    private QuestionResponse convertToResponse(
            Question question) {

        QuestionResponse response =
                new QuestionResponse();

        response.setQuestionId(
                question.getQuestionId()
        );

        response.setSkillId(
                question.getSkill().getSkillId()
        );

        response.setQuestion(
                question.getQuestion()
        );

        response.setOptionA(
                question.getOptionA()
        );

        response.setOptionB(
                question.getOptionB()
        );

        response.setOptionC(
                question.getOptionC()
        );

        response.setOptionD(
                question.getOptionD()
        );

        return response;
    }
}