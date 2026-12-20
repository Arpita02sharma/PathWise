package com.pathwise.service;

import com.pathwise.entity.Question;
import com.pathwise.repository.QuestionRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class QuestionService {

    private final QuestionRepository questionRepository;

    public QuestionService(QuestionRepository questionRepository) {
        this.questionRepository = questionRepository;
    }

    public List<Question> getAllQuestions() {
        return questionRepository.findAllByOrderByQuestionIdAsc();
    }

    public Question getQuestionById(Integer id) {
        return questionRepository.findById(id).orElse(null);
    }
}