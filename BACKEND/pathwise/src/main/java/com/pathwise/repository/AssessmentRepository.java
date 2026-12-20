package com.pathwise.repository;

import com.pathwise.entity.Assessment;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AssessmentRepository extends JpaRepository<Assessment, Integer> {

    @EntityGraph(attributePaths = "skill")
    List<Assessment> findByUser_UserIdOrderByAttemptedAtAscResultIdAsc(Integer userId);

    record LatestScore(Integer skillId, String skillName, Integer currentLevel) {}

    // Keep skills in first-attempt order, but return only their latest scores.
    // MySQL sorts undated attempts first in ascending order. Result IDs break ties.
    @Query(value = """
            SELECT a.skill_id, s.skill_name, a.skill_level
            FROM (
                SELECT skill_id, skill_level,
                       ROW_NUMBER() OVER (
                           PARTITION BY skill_id ORDER BY attempted_at DESC, result_id DESC
                       ) AS latest_attempt,
                       FIRST_VALUE(attempted_at) OVER history AS first_at,
                       FIRST_VALUE(result_id) OVER history AS first_id
                FROM assessment_results
                WHERE user_id = :userId
                WINDOW history AS (PARTITION BY skill_id ORDER BY attempted_at, result_id)
            ) a
            JOIN skills s ON s.skill_id = a.skill_id
            WHERE a.latest_attempt = 1
            ORDER BY a.first_at, a.first_id
            """, nativeQuery = true)
    List<LatestScore> findLatestScores(@Param("userId") Integer userId);
}
