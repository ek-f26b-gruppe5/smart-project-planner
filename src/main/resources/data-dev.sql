INSERT
IGNORE INTO app_user (id, name, email, password_hash, role) VALUES
    (1, 'Manager',  'manager@spp.dk', '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'MANAGER'),
    (2, 'Employee', 'employee@spp.dk', '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE');

-- Demo data, so a fresh dev database has something to click through.
-- Runs on every start, and INSERT IGNORE skips rows that are already there.
-- The ids start at 100, so they don't collide with rows you create by hand (those start at 1).

-- Two more employees (same password as the users above), so tasks can have several assignees
INSERT IGNORE INTO app_user (id, name, email, password_hash, role) VALUES
    (100, 'Anna Andersen', 'anna@spp.dk', '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE'),
    (101, 'Bo Berg',       'bo@spp.dk',   '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE');

INSERT IGNORE INTO project (id, manager_id, name, description, start_date, deadline) VALUES
    (100, 1, 'Demo: Ny webshop', 'Redesign af kundens webshop med ny checkout', '2027-01-04', '2027-03-26');

INSERT IGNORE INTO sub_project (id, project_id, name, status, start_date, deadline) VALUES
    (100, 100, 'Design og prototype',   'IN_PROGRESS', '2027-01-04', '2027-01-29'),
    (101, 100, 'Udvikling af checkout', 'NOT_STARTED', '2027-02-01', '2027-03-19');

-- A task with two subtasks, a task without, and a task in the second subproject
INSERT IGNORE INTO task (id, sub_project_id, parent_task_id, name, description, hours, deadline) VALUES
    (100, 100, NULL, 'Skitser af checkout-flow', NULL, 16, '2027-01-15'),
    (101, 100, 100,  'Skitse af kurven',         NULL,  6, '2027-01-12'),
    (102, 100, 100,  'Skitse af betaling',       NULL, 10, '2027-01-15'),
    (103, 100, NULL, 'Brugertest af prototype',  NULL,  8, '2027-01-29'),
    (104, 101, NULL, 'Byg kurven',               NULL, 24, '2027-02-26');

-- US13: assignees on tasks and subtasks. "Brugertest af prototype" has nobody, to show the dash
INSERT IGNORE INTO task_user (task_id, user_id) VALUES
    (100, 2),
    (101, 100),
    (102, 2),
    (102, 101),
    (104, 101);