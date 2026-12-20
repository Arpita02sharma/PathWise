# How PathWise makes a recommendation

[Setup](../README.md) · [REST reference](API.md) · [Migration review](MIGRATION.md)

## Follow one request

A student selects Java and submits answers. The browser sends the user ID, skill ID and an ordered list of choices. The backend owns the score.

1. **Spring Security** checks the bearer token before a protected request reaches a controller.
2. **AssessmentController** validates the input DTO and checks the user ID against the authenticated subject.
3. **AssessmentService** looks up the student's saved career, checks that Java belongs to it, loads the questions in ID order and scores the choices.
4. **Spring Data JPA repositories** use Hibernate to read from MySQL and save one assessment row inside a transaction.
5. **AssessmentResultResponse** returns the score and answer review. The browser then requests roadmap generation separately. If only that step fails, it can retry the roadmap without submitting the quiz twice.

The same structure applies to other requests. Controllers handle HTTP, services apply rules and repositories read or write data. Entities map to tables. Data transfer objects (DTOs) select the fields sent to the browser. For example, a question response omits its answer key and an assessment history entry omits the review.

Source packages are under [com.pathwise](../BACKEND/pathwise/src/main/java/com/pathwise). The [global exception handler](../BACKEND/pathwise/src/main/java/com/pathwise/exception/GlobalExceptionHandler.java) handles common input and service errors. Security filters can reject a request before this handler runs.

## Authentication and access

- Registration checks the career and stores a BCrypt password hash. Login uses the password encoder to compare the submitted value with the stored hash.
- Successful login issues an HS256 JWT with issuer `pathwise`, the user ID as its subject, an issue time and a one-hour expiry. The API validates the signature, issuer, expiry and positive numeric subject. The only response that returns a token is successful login.
- A valid token identifies the student. Ownership checks decide whether that student can read a particular profile, assessment or roadmap. Career-dependent operations also check the saved career. Public catalog reads are limited to careers.
- The browser stores the session in `localStorage` under `pathwiseUser`. Signing out clears the browser session. A token already copied elsewhere can remain valid until expiry. JavaScript can read this storage, so an XSS issue could expose the session. See [OWASP's browser storage guidance](https://cheatsheetseries.owasp.org/cheatsheets/HTML5_Security_Cheat_Sheet.html).
- The guarded test launcher creates a fresh signing key in memory. It does not require a shared signing secret. Never put credentials or session values into URLs, documentation or logs.

See [SecurityConfig](../BACKEND/pathwise/src/main/java/com/pathwise/config/SecurityConfig.java), [JwtConfig](../BACKEND/pathwise/src/main/java/com/pathwise/config/JwtConfig.java) and [JwtService](../BACKEND/pathwise/src/main/java/com/pathwise/service/JwtService.java).

## Data model

These are the eight tables in the verified test design. See [database compatibility checks](MIGRATION.md) for an existing fixture.

| Table | Primary key | Purpose and relationships |
| --- | --- | --- |
| `career_roles` | `career_id` | One career can be selected by many users. |
| `users` | `user_id` | Each user has one saved `career_id`. Email is required and unique. |
| `skills` | `skill_id` | A skill can be required by several careers. |
| `role_skills` | `career_id, skill_id` | Joins careers to skills. Each pair has its own `required_level`. |
| `questions` | `question_id` | Many questions per `skill_id`, each with four options and a private answer key. |
| `projects` | `project_id` | Many projects per `skill_id`, with a description and difficulty. |
| `assessment_results` | `result_id` | Each `user_id, skill_id` pair can have many attempts with a score and optional UTC time. |
| `roadmaps` | `roadmap_id` | At most one saved row per `user_id, skill_id` pair, with current level, target, learning text and status. |

Nine foreign keys connect the tables. Parent updates and deletes are restrictive. Four checks keep required levels, scores and both roadmap levels within 0–100. Multiple attempts are deliberate. Making the assessment pair unique would break history.

## Scores, history and recommendations

### Quiz score

[AssessmentService](../BACKEND/pathwise/src/main/java/com/pathwise/service/AssessmentService.java) uses up to ten questions for the selected skill, ordered by ascending question ID. The answer count must match the questions loaded. Choices are single letters A through D, accepted in either case.

```text
score = floor(100 × correct answers / questions asked)
```

For example, two correct answers out of three score 66%. An empty question set is rejected. New attempts store UTC time with microsecond precision. Old attempts without a reliable date retain NULL and display “Date unavailable”.

The history API sorts undated attempts first, then dated attempts from oldest to newest. Higher result IDs win timestamp ties, including among undated attempts. The dashboard initially shows three distinct skills in order of most recent assessment. Each row starts collapsed. Students can expand a skill to see its dated attempts or use the history button to reveal older skills. Comparisons use the two latest scores for each skill.

- Percentage point change equals latest minus previous.
- Relative change equals 100 × change divided by previous, rounded to one decimal. A change from 40 to 60 is +20 points and +50% relative.
- The first attempt has no comparison. When the previous score was zero, only the point change is available.

### Career readiness

[SkillGapService](../BACKEND/pathwise/src/main/java/com/pathwise/service/SkillGapService.java) uses the latest score, even after a decline. For every skill required by the saved career, an unassessed skill contributes zero. A recorded zero counts as assessed.

```text
gap per skill    = max(target − latest score, 0)
earned per skill = min(latest score, target)
readiness        = 100 × sum(earned) / sum(targets)
```

| Required skill | Target | Latest score | Earned | Gap |
| --- | ---: | ---: | ---: | ---: |
| Java | 80 | 90 | 80 | 0 |
| SQL | 70 | 60 | 60 | 10 |
| Data Structures | 60 | Unassessed | 0 | 60 |
| **Total** | **210** | | **140** | **70** |

Readiness is **66.7%** after rounding to one decimal. Java's extra ten points cannot cover the SQL gap. When total targets equal zero, the API returns an unavailable percentage and the dashboard displays a dash. The largest gaps appear first, with ascending skill ID breaking ties. Unrelated attempts remain visible in full analysis with no target or gap.

### Roadmap and projects

[RoadmapService](../BACKEND/pathwise/src/main/java/com/pathwise/service/RoadmapService.java) uses only assessed skills required by the career. Completion equals 100 × skills at target divided by assessed career skills, or zero if none are assessed. In the example, one of two assessed skills meets its target, so completion is **50%**.

A list GET builds a current preview. A new item can have a null ID. Only explicit generation saves the roadmap. Existing rows keep their IDs, and the stored status can change after reassessment. Reading a saved item by ID can show older values until generation succeeds.

[ProjectService](../BACKEND/pathwise/src/main/java/com/pathwise/service/ProjectService.java) considers assessed career skills with a positive gap. Below 60% it selects Beginner projects. From 60% it selects Intermediate projects. In this example only SQL qualifies, and only if the catalog has a matching project. Learning links are shared by skill name in [script.js](../FRONTEND/script.js). The dashboard previews the two largest gaps. Full skill analysis keeps the complete list. Neither preview changes the readiness calculation.

## What changed in database access

Previously, analysis loaded the whole history and some lookups ran once per skill. The [assessment query](../BACKEND/pathwise/src/main/java/com/pathwise/repository/AssessmentRepository.java) ranks each user's results within each skill and returns one latest score while retaining first-attempt skill order. The history endpoint still returns every attempt. Entity graphs fetch related skills in the same query. Project and roadmap lookups collect the eligible IDs before querying.

The Phase 4 comparison used the same synthetic user on `pathwise_test`. Hibernate counted prepared SQL statements with the persistence context cleared before each GET.

| GET | Before | After |
| --- | ---: | ---: |
| `/api/assessments` | 4 | 1 |
| `/api/skill-gaps` | 5 | 3 |
| `/api/skill-gaps/readiness` | 6 | 4 |
| `/api/projects/recommend` | 6 | 4 |
| `/api/roadmaps` | 6 | 4 |
| `/api/questions` | 5 | 1 |
| `/api/projects` | 5 | 1 |
| **Total** | **37** | **18** |

That is 19 fewer statements, about 51% on this fixture. Counts vary with the data. The comparison covered reads only. It did not measure elapsed time or throughput. One transaction or one call to `saveAll` may still involve several SQL writes. The [integration tests](../BACKEND/pathwise/src/test/java/com/pathwise/PathwiseApplicationTests.java) check query bounds and compare the latest scores with ordered history.
