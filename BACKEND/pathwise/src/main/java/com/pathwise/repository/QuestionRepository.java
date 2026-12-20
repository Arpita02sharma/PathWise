package com.pathwise.repository;

import com.pathwise.entity.Question;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface QuestionRepository extends JpaRepository<Question, Integer> {

    @EntityGraph(attributePaths = "skill")
    List<Question> findAllByOrderByQuestionIdAsc();

    @EntityGraph(attributePaths = "skill")
    List<Question> findTop10BySkill_SkillIdOrderByQuestionIdAsc(Integer skillId);
}
