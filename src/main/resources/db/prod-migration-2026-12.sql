-- Production migration, December 2026: brings the Azure database up to the schema in schema.sql.
--
-- Why by hand: production never runs schema.sql by itself (spring.sql.init.mode=never), and
-- CREATE TABLE IF NOT EXISTS doesn't change a table that already exists. Tables created before
-- US15 and US16 therefore lack the columns those stories added.
--
-- How, in MySQL Workbench, connected to the Azure database:
--   1. Select the database: USE <database name>;   (the name in PROD_DATABASE_URL)
--   2. Run src/main/resources/schema.sql: creates the tables production doesn't have yet,
--      and the competence list (US14).
--   3. Run this file: adds the columns that older tables lack.
--   4. Run the check at the bottom and compare it with the expected numbers.
-- Every step can run again without harm. Azure keeps automatic backups of the server (7 days by default).

-- ---------- US16: capacity, app_user.weekly_hours ----------
SET @missing := (SELECT COUNT(*) = 0 FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'app_user' AND COLUMN_NAME = 'weekly_hours');
SET @ddl := IF(@missing,
    'ALTER TABLE app_user
         ADD COLUMN weekly_hours INT NOT NULL DEFAULT 37,
         ADD CONSTRAINT chk_app_user_weekly_hours CHECK (weekly_hours BETWEEN 0 AND 60)',
    'SELECT ''app_user.weekly_hours already exists'' AS info');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- US15: the competence a task requires, task.competence_id ----------
-- Needs the competence table, which step 2 (schema.sql) creates
SET @missing := (SELECT COUNT(*) = 0 FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'task' AND COLUMN_NAME = 'competence_id');
SET @ddl := IF(@missing,
    'ALTER TABLE task
         ADD COLUMN competence_id INT NULL,
         ADD CONSTRAINT fk_task_competence FOREIGN KEY (competence_id) REFERENCES competence (id) ON DELETE SET NULL',
    'SELECT ''task.competence_id already exists'' AS info');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- Check ----------
-- Expected: app_user 6, competence 2, employee_competence 2, project 6, sub_project 6, task 9, task_user 2.
-- A lower number means a table is older than schema.sql: compare its columns with schema.sql before releasing.
SELECT TABLE_NAME AS table_name, COUNT(*) AS columns
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
GROUP BY TABLE_NAME
ORDER BY TABLE_NAME;

-- Expected: 5 competences (Projektledelse, UX-design, Frontend, Integration, Test)
SELECT COUNT(*) AS competences FROM competence;
