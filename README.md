# PathWise

**Enhanced and maintained by Arpita Sharma**

PathWise helps students compare their current skills with the requirements of a chosen career. The student takes a short quiz, reviews the answers and sees which skills need the most practice. Java services calculate scores and recommendations from stored rules.

For example, a student scores **60% in Java** against an **80% target**. The dashboard shows a **20 percentage point gap**. While the gap remains, the project page looks for an Intermediate Java project. A later attempt can raise or lower the score.

## What students can do

- Register with a career goal and sign in to a personal dashboard.
- Take up to ten multiple-choice questions per required skill and review answers immediately after submission.
- Compare scores for the three most recently assessed skills. Expand any row for its attempts, or select **View full assessment history** for the remaining skills.
- See career readiness and two priority skills. **View full skill analysis** shows all required skills, including unassessed and completed skills. The frontend maps 30 readings to 15 skills.
- Follow a learning roadmap, open skill-specific resources and find practice projects.

**Career readiness** counts all required skills and caps each score at its target. **Roadmap completion** counts assessed career skills that meet their targets. [See the worked example and backend design](docs/BACKEND.md).

## Technology

| Area | Used here |
| --- | --- |
| Backend | Java 25, Spring Boot 4.1.1, Spring MVC, REST and JSON, Bean Validation |
| Authentication | Spring Security, JWT bearer authentication and BCrypt |
| Data | MySQL, SQL, Spring Data JPA and Hibernate |
| Frontend | HTML, CSS and JavaScript using the browser Fetch API |
| Build and checks | Maven Wrapper 3.9.16, JUnit, MockMvc and Mockito. Previous manual checks used Chrome and Postman. |

The [Maven project](BACKEND/pathwise/pom.xml) declares the Java and Spring Boot versions. The latest-score query uses MySQL window functions.

## Release contents

[PUBLICATION_FILES.txt](PUBLICATION_FILES.txt) lists every file in this source release. The frontend includes its artwork in HTML, CSS and JavaScript. External fonts and reading links use the network.

```text
BACKEND/pathwise/
  pom.xml, mvnw, mvnw.cmd       Build and wrapper
  src/main/java/com/pathwise/   Controllers, services, DTOs, entities and repositories
  src/test/java/com/pathwise/   MVC tests, database guards and local test launcher
  src/test/resources/           Test settings and mock configuration
  config/                       Database environment template
  src/main/resources/           Application settings template
  sql/                          Optional read-only schema checks
FRONTEND/
  index.html                    Start page
  register.html, login.html     Account forms
  dashboard.html                Readiness and attempt history
  assessment.html               Questions and immediate review
  skill-analysis.html            Skill gaps and learning links
  roadmap.html, projects.html   Roadmap and recommendations
  script.js, style.css          Browser logic and presentation
docs/                           Technical reference and review guides
```

## Local setup

### 1. Build without a database

Use JDK 25 and the included Maven Wrapper. Run these commands from the project root in a POSIX shell. The first build needs access to Maven artifacts unless they are already cached.

```sh
cd BACKEND/pathwise
sh mvnw test-compile
```

To run only the database-free MVC and isolation tests, leave the test database variables unset and use the following command in the same directory.

```sh
sh mvnw -Dtest=SecurityAndStabilityTests,TestDatabaseIsolationTests test
```

On Windows, use `mvnw.cmd` in place of `sh mvnw`. A plain full test run can include database writes when the integration environment is configured.

### 2. Check the isolated database prerequisite

The guarded demo uses [application-test.properties](BACKEND/pathwise/src/test/resources/application-test.properties) directly. Leave the two `.example` files inactive for this demo. The [schema check](BACKEND/pathwise/sql/verify-test-schema.sql) reads metadata only. See [database compatibility](docs/MIGRATION.md) before using an existing fixture.

The interactive demo requires an **existing, separately provisioned** local MySQL schema named `pathwise_test`. The complete V2 source tree supports a build and database-free tests without that schema. It does not include a complete demo database or a seed script.

- Verify the server, catalog, synthetic fixture marker and [eight-table schema](docs/BACKEND.md) including `assessment_results.attempted_at`. The database must have no triggers or cross-schema foreign keys.
- Use only approved synthetic data and an account limited to the test schema. If the fixture is unavailable, stop after step 1. Never substitute the original database, copy student records or replay historical SQL files.
- Supply the following variables privately to the test launcher. Keep credentials out of files shared with Git, command history and screenshots.

| Variable | Purpose |
| --- | --- |
| `PATHWISE_TEST_DB_URL` | Must equal `jdbc:mysql://localhost:3306/pathwise_test` |
| `PATHWISE_TEST_DB_USERNAME` | Local test account |
| `PATHWISE_TEST_DB_PASSWORD` | Private credential for that account |

### 3. Start the guarded backend

After verifying isolation, use the test entry point from `BACKEND/pathwise`. Use only the guarded launcher for the demo. The default application launcher does not perform these isolation checks.

```sh
sh mvnw -Dspring-boot.run.main-class=com.pathwise.PathwiseTestServer spring-boot:test-run
```

The [test launcher](BACKEND/pathwise/src/test/java/com/pathwise/PathwiseTestServer.java) selects the test configuration, checks the target before loading application beans and generates a signing key for this run. Automatic schema changes and SQL initialization are disabled. A restart invalidates earlier test sessions. See the [Spring Boot Maven test-run reference](https://docs.spring.io/spring-boot/maven-plugin/run.html).

### 4. Serve the frontend

In a second terminal at the project root, serve only `FRONTEND` on loopback using the [JDK web server](https://docs.oracle.com/en/java/javase/25/docs/specs/man/jwebserver.html). Keep this local.

```sh
"$(/usr/libexec/java_home -v 25)/bin/jwebserver" -b 127.0.0.1 -p 5500 -d "$PWD/FRONTEND"
```

The command above uses the macOS JDK path. On other systems use the JDK 25 `jwebserver` executable with the same arguments. Open [the home page](http://127.0.0.1:5500/index.html). The frontend calls `http://localhost:8080`. Either `localhost` or `127.0.0.1` on port 5500 is allowed by local CORS.

For a read-only smoke check, open [the career catalog](http://localhost:8080/api/careers) and compare it with the registration dropdown. Registration, quiz submission and roadmap generation write data. Use them only with explicit permission in the isolated environment. Stop both processes with Ctrl+C when finished.

## Application configuration templates

The [application settings](BACKEND/pathwise/src/main/resources/application.properties.example) and [database settings](BACKEND/pathwise/config/application.properties.example) are inert examples for a separately authorized environment. To prepare that configuration, copy each example beside itself without the `.example` suffix before building, and use `BACKEND/pathwise` as the working directory. The main configuration imports `./config/application.properties`.

Supply `PATHWISE_DB_URL`, `PATHWISE_DB_USERNAME` and `PATHWISE_DB_PASSWORD` privately for the intended MySQL schema. Supply `JWT_SECRET` as Base64-encoded random bytes with at least 32 bytes before encoding. Keep actual values out of files, commands and logs. These variables are separate from the guarded test environment.

## Technical notes

- [Architecture, database relationships, scoring and SQL measurements](docs/BACKEND.md)
- [REST endpoints, access rules and response fields](docs/API.md)
- [Database compatibility and read-only checks](docs/MIGRATION.md)
- [Verification results and measurement limits](docs/BACKEND.md#what-changed-in-database-access)

On the recorded synthetic fixture, seven GET requests used **18 SQL statements after optimization, down from 37**. This measures database statement counts. No latency or large-scale benchmark was performed.

## Original author and license

PathWise builds on [PathIQ](https://github.com/YUSHRA72/PathIQ), originally developed by [Yushra Ubaid (YUSHRA72)](https://github.com/YUSHRA72).

The PathWise enhancements include authenticated access, assessment history and review, readiness calculations, learning links and targeted tests.

The reviewed local upstream revision contains no project-level license. Redistribution permission remains unconfirmed. Verify the applicable terms or obtain permission from the rights holder before publication. No new license is assigned here. See [GitHub's repository licensing guidance](https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/customizing-your-repository/licensing-a-repository).
