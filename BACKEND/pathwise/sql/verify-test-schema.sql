-- Optional metadata checks for a read-only session on the isolated test schema.
-- Check active_schema = pathwise_test and read_only_session = 1 first.
SELECT DATABASE() AS active_schema, VERSION() AS mysql_version,
       @@session.transaction_read_only AS read_only_session,
       @@session.sql_mode AS sql_mode,
       @@session.foreign_key_checks AS fk_checks,
       @@session.unique_checks AS unique_checks;

-- Expect 8 InnoDB tables and 40 columns. No application records are read.
SELECT COUNT(*) AS innodb_tables
FROM information_schema.tables
WHERE DATABASE() = 'pathwise_test' AND table_schema = DATABASE()
  AND table_type = 'BASE TABLE' AND engine = 'InnoDB';

SELECT COUNT(*) AS column_count,
       SUM(table_name = 'assessment_results' AND column_name = 'attempted_at'
           AND data_type = 'datetime' AND datetime_precision = 6
           AND is_nullable = 'YES' AND column_default IS NULL) AS valid_timestamp_columns
FROM information_schema.columns
WHERE DATABASE() = 'pathwise_test' AND table_schema = DATABASE();

-- Expect 8 primary keys, 9 foreign keys, 2 additional unique keys and 4 checks.
SELECT constraint_type, COUNT(*) AS enforced_constraints
FROM information_schema.table_constraints
WHERE DATABASE() = 'pathwise_test' AND table_schema = DATABASE()
  AND enforced = 'YES'
GROUP BY constraint_type;

-- Both counts should be zero.
SELECT COUNT(*) AS trigger_count
FROM information_schema.triggers
WHERE DATABASE() = 'pathwise_test' AND trigger_schema = DATABASE();

SELECT COUNT(*) AS external_references
FROM information_schema.key_column_usage
WHERE DATABASE() = 'pathwise_test'
  AND ((table_schema = DATABASE() AND referenced_table_schema <> DATABASE())
    OR (referenced_table_schema = DATABASE() AND table_schema <> DATABASE()));
