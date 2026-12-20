# PathWise REST API

[Setup](../README.md) · [Backend rules](BACKEND.md)

The local base URL is `http://localhost:8080`. The paths below include `/api`. Send request bodies as JSON. Use HTTP query parameters for the ID pairs shown in the tables. IDs in braces belong in the URL path.

For protected requests, use the **Authorization** header with the **Bearer** scheme and the token obtained at login. Keep the value private. The authenticated subject determines the account. A client-supplied ID cannot grant access to another student's records.

## Accounts and public careers

| Method | Path | Access | Expected result |
| --- | --- | --- | --- |
| GET | `/api/careers` | Public | Career list with `careerId` and `careerName`. |
| GET | `/api/careers/{id}` | Public | One career when found. |
| POST | `/api/users` | Public | Creates a user. Returns 201 and a profile. |
| POST | `/api/users/login` | Public | Returns 200 and session information for valid credentials. |
| GET | `/api/users/{id}` | Owner | Profile with `userId`, `name`, `email`, `careerId` and `careerName`. |

Registration requires `name` (up to 100 characters), `email` (valid address, up to 254 characters), `password` (at least eight characters and at most 72 UTF-8 bytes) and a positive, existing `careerId`. Optional fields are `education` (up to 255 characters), `semester` (1–12) and weekly `learningHours` (1–168).

Login takes `email` and `password`. The minimum length applies to new registrations. Successful login returns `userId`, `name`, `email`, `message`, `token`, `tokenType` and `expiresIn` in seconds (3600). Invalid credentials receive the same generic 401 response. Passwords and hashes are never response fields.

## Authenticated catalog reads

| Method | Path | Expected result |
| --- | --- | --- |
| GET | `/api/skills` | Skill IDs and names. |
| GET | `/api/skills/{id}` | One skill when found. |
| GET | `/api/role-skills` | Mappings with `careerId`, `skillId` and `requiredLevel`. |
| GET | `/api/questions` | Questions ordered by ID across skills. The browser filters the selected skill. |
| GET | `/api/questions/{id}` | One question when found. |
| GET | `/api/projects` | Project catalog. |
| GET | `/api/projects/{id}` | One project. |
| GET | `/api/projects/skill/{skillId}` | Projects for one skill. |

Questions expose `questionId`, `skillId`, `question` and `optionA` through `optionD`. The answer key is excluded. Project fields are `projectId`, nested `skill`, `projectName`, `projectDescription` and `difficulty`.

## Assessments

| Method | Path | Owner-only behavior |
| --- | --- | --- |
| POST | `/api/assessments` | Scores and saves one complete attempt. Returns 200 with the score and immediate review. |
| GET | `/api/assessments` | Returns the authenticated user's complete history, oldest first. No user parameter is needed. |
| GET | `/api/assessments/{id}` | Returns one stored result after checking ownership. |

The POST body contains `userId`, `skillId` and `answers`. The skill must belong to the saved career. Supply one A–D choice per question, in ascending question ID order, up to ten. For a skill with exactly three questions, an illustrative request body is shown below. These IDs and choices are fictional.

```json
{
  "userId": 101,
  "skillId": 12,
  "answers": ["B", "D", "A"]
}
```

The server calculates `skillLevel`. Stored results include `resultId`, `user.userId`, `skill.skillId`, `skill.skillName`, `skillLevel` and `attemptedAt` (UTC or null). Only a successful submission adds `correctCount` and `review`. Each review entry contains `questionId`, `question`, `selectedAnswer`, `correctAnswer` and `correct`. History cannot reconstruct an answer review.

## Personal analysis, roadmap and recommendations

Where the table says **both**, send `userId` and `careerId` as query parameters. Each must match the authenticated user's profile. For example, `GET /api/skill-gaps/readiness?userId=101&careerId=3` is valid only for that owner and saved career.

| Method | Path | Query parameters | Result |
| --- | --- | --- | --- |
| GET | `/api/skill-gaps` | Both | Assessed skills required by the career. |
| GET | `/api/skill-gaps/full` | Both | Also includes missing requirements and unrelated attempts. |
| GET | `/api/skill-gaps/readiness` | Both | Readiness totals and required skills in gap priority order. |
| GET | `/api/projects/recommend` | Both | Matching projects for assessed skills below target. |
| GET | `/api/roadmaps` | Both or neither | Latest preview. Omitting both uses the token owner and saved career. |
| GET | `/api/roadmaps/{id}` | None | One saved item belonging to the caller. |
| GET | `/api/roadmaps/progress` | Required `userId`, optional `careerId` | Numeric completion percentage. |
| POST | `/api/roadmaps/generate` | Both | Creates or updates eligible items and returns their saved values. No request body. |

- Gap rows contain `skillId`, `skillName`, `assessed`, `currentLevel`, `requiredLevel` and `gap`. An unrelated attempt has null target and gap. An unassessed requirement has zero current level and `assessed` set to false.
- Readiness includes `readinessPercentage`, `earnedPoints`, `requiredPoints`, `assessedCount`, `unassessedCount`, `gapCount` and `skills`. With no positive targets the percentage is null.
- Roadmaps contain `roadmapId`, `currentLevel`, `targetLevel`, `learningResource`, `status`, nested `skill` and `user.userId`. The preview ID can be null. Status is `IN_PROGRESS` or `COMPLETED`.

All GETs are read-only. The frontend can retry failed generation after a confirmed quiz save. If the assessment POST result is unknown, check history first. Sending another assessment creates another attempt.

## Restricted routes and errors

Spring Security blocks the following controller routes for signed-in students. They are listed to explain the access boundary.

| Method | Path | Reason |
| --- | --- | --- |
| GET | `/api/users` | User listing is private. |
| DELETE | `/api/users/{id}` | Account deletion is disabled. |
| POST | `/api/careers` | Catalog creation is blocked. |
| DELETE | `/api/careers/{id}` | Catalog deletion is blocked. |
| POST | `/api/projects` | Catalog creation is blocked. |
| POST | `/api/roadmaps` | Only assessment-based generation is allowed. |
| PUT | `/api/roadmaps/{id}/status` | Scores determine status. |

Other catalog writes are denied. Local CORS preflight is allowed for the configured frontend origins.

| Status | Typical cause |
| --- | --- |
| 400 | Malformed JSON, invalid inputs, wrong answer count, missing parameter or an ineligible skill. |
| 401 | Invalid login or missing, expired or invalid authentication on a protected request. |
| 403 | Wrong owner, different saved career or a blocked operation. |
| 404 | Missing profile, assessment, saved roadmap or project where the endpoint checks for absence. |
| 409 | Registration with an already registered email. |
| 500 | An invalid stored answer key prevents scoring. |

Many validation errors use a JSON `message` field. Some rejections have an empty body. Missing single career, skill or question reads can return an empty or null response with HTTP 200. Check the status and body before using a result.

Compare route definitions in the [controllers](../BACKEND/pathwise/src/main/java/com/pathwise/controller) with the [security rules](../BACKEND/pathwise/src/main/java/com/pathwise/config/SecurityConfig.java) to see which operations are available.
