# Database compatibility

[Setup](../README.md) · [Data model](BACKEND.md#data-model)

This source release expects a separately provisioned MySQL database. It contains no database dump, student records, question bank or migration runner. Automatic schema changes and SQL initialization are disabled in the supplied settings.

## Read-only checks for an existing test fixture

1. Confirm the local server identity and select the isolated `pathwise_test` schema with a read-only session. Run the first query in [verify-test-schema.sql](../BACKEND/pathwise/sql/verify-test-schema.sql) separately. Stop unless the schema matches, the session is read-only and both foreign key and uniqueness checks are enabled.
2. Review the other metadata queries. Expect eight InnoDB tables, 40 columns, one nullable microsecond attempt timestamp, eight primary keys, nine foreign keys, two additional unique keys and four enforced percentage checks. Investigate any triggers or references across schemas.
3. Compare actual definitions with the [data model](BACKEND.md#data-model). Matching counts alone cannot confirm names, key ordering, relationships or constraints. The [guarded test launcher](../BACKEND/pathwise/src/test/java/com/pathwise/PathwiseTestServer.java) also requires the existing synthetic fixture marker.

## Existing installations

The account email must be unique. A roadmap has one row per user and skill. Assessments allow repeated attempts. Keep unknown historical dates NULL and preserve all scores, attempt IDs and generated IDs. Use `DATETIME(6)` for `assessment_results.attempted_at`. New submissions provide UTC timestamps.

Historical test alterations were specific to a previous schema and are excluded. If the schema differs, stop before starting the application. Plan any migration separately with the database owner, check for conflicting rows and verify a private backup by restoring it to a separate instance. Never replay earlier changes against a shared database.
