-- Workforce Management demo data for a local PostgreSQL database.
-- Run after Flyway V1-V3. All demo logins use the local test password 12345678.
-- Change 'off' to 'on' below to add 50 runnable, one-row CSV import jobs.
BEGIN;
SET LOCAL search_path TO public;
SET LOCAL workforce_demo.include_queued TO 'off';
SELECT pg_advisory_xact_lock(71001);

DO $seed$
DECLARE
    demo_hash constant text := '$2a$12$GRlaNqvYxJHxfgkie8iniuJJt9kPoxgGXfJSR.E.INF6RLAvrykoe';
    today constant date := current_date;
    yr constant integer := extract(year FROM current_date)::integer;
    divisions constant text[] := ARRAY['People', 'Engineering', 'Finance', 'Operations', 'Sales',
        'Marketing', 'Customer Support', 'Product', 'Compliance', 'Administration'];
    regions constant text[] := ARRAY['North', 'South', 'East', 'West'];
    first_names constant text[] := ARRAY['Aarav', 'Anika', 'Diya', 'Ishaan', 'Kavya', 'Maya',
        'Meera', 'Neel', 'Nisha', 'Priya', 'Rohan', 'Sana', 'Tara', 'Vihaan', 'Zoya', 'Arjun'];
    last_names constant text[] := ARRAY['Shah', 'Rao', 'Mehta', 'Nair', 'Das', 'Kapoor', 'Menon', 'Verma'];
    titles constant text[] := ARRAY['Analyst', 'Coordinator', 'Associate', 'Specialist', 'Advisor', 'Consultant'];
    type_codes constant text[] := ARRAY['CASUAL', 'SICK', 'EARNED'];
    department_ids bigint[] := ARRAY[]::bigint[];
    employee_ids bigint[] := ARRAY[]::bigint[];
    position_ids bigint[] := ARRAY[]::bigint[];
    workflow_ids bigint[] := ARRAY[]::bigint[];
    balance_ids bigint[] := ARRAY[]::bigint[];
    type_ids bigint[] := ARRAY[]::bigint[];
    manager_ids bigint[] := ARRAY[]::bigint[];
    hr_user_id bigint;
    new_id bigint;
    job_id bigint;
    request_id bigint;
    manager_step_id bigint;
    hr_step_id bigint;
    manager_id bigint;
    scope_idx integer;
    department_idx integer;
    workflow_base integer;
    type_idx integer;
    request_date date;
    request_state text;
    manager_state text;
    hr_state text;
    manager_at timestamptz;
    hr_at timestamptz;
    job_time timestamptz;
    code text;
    account_name text;
    account_role text;
    position_title text;
    n integer;
BEGIN
    IF EXISTS (SELECT 1 FROM departments WHERE department_code = 'WFDEMO_DEPT_01') THEN
        RAISE NOTICE 'WFDEMO dataset already exists. Existing demo records were left unchanged.';
        RETURN;
    END IF;

    FOR n IN 1..3 LOOP
        SELECT id INTO STRICT new_id FROM leave_types WHERE leave_types.code = type_codes[n];
        type_ids[n] := new_id;
    END LOOP;

    FOR n IN 1..50 LOOP
        scope_idx := 1 + (n - 1) % 10;
        INSERT INTO departments(department_code, department_name, description, parent_department_id, is_active)
        VALUES (
            'WFDEMO_DEPT_' || lpad(n::text, 2, '0'),
            CASE WHEN n <= 10 THEN 'Demo ' || divisions[scope_idx]
                 ELSE divisions[scope_idx] || ' - ' || regions[(n - 1) / 10] END,
            'Synthetic workforce sample',
            CASE WHEN n > 10 THEN department_ids[scope_idx] END,
            n <= 48
        )
        RETURNING id INTO new_id;
        department_ids[n] := new_id;
    END LOOP;

    FOR n IN 1..64 LOOP
        code := 'WFDEMO_EMP_' || lpad(n::text, 2, '0');
        department_idx := CASE WHEN n > 60 THEN n - 60 ELSE 1 + (n - 1) % 48 END;
        manager_id := CASE WHEN n BETWEEN 2 AND 10 THEN employee_ids[1]
                           WHEN n > 10 THEN employee_ids[2 + (n - 11) % 9] END;
        INSERT INTO employees(employee_id, first_name, last_name, email, date_of_joining, department_id,
                              manager_id, employment_status)
        VALUES (code, first_names[1 + (n - 1) % 16], last_names[1 + (n - 1) / 8],
                lower(code) || '@example.com', today - (730 + n * 3), department_ids[department_idx], manager_id,
                CASE WHEN n > 60 THEN 'INACTIVE' ELSE 'ACTIVE' END)
        RETURNING id INTO new_id;
        employee_ids[n] := new_id;
        manager_ids[n] := manager_id;

        account_name := CASE WHEN n = 1 THEN 'wfdemo_hr'
                             WHEN n <= 10 THEN 'wfdemo_manager' || lpad(n::text, 2, '0')
                             ELSE 'wfdemo_employee' || lpad(n::text, 2, '0') END;
        account_role := CASE WHEN n = 1 THEN 'HR_ADMIN' WHEN n <= 10 THEN 'MANAGER' ELSE 'EMPLOYEE' END;
        INSERT INTO users(employee_id, username, password_hash, is_enabled)
        VALUES (employee_ids[n], account_name, demo_hash, n <= 60)
        RETURNING id INTO new_id;
        IF n = 1 THEN
            hr_user_id := new_id;
        END IF;
        INSERT INTO user_roles(user_id, role_id)
        SELECT new_id, r.id FROM roles r WHERE r.role_name = account_role;

        type_idx := 1 + (n - 1) % 3;
        INSERT INTO leave_balances(employee_id, leave_type_id, balance_year, allocated_days)
        SELECT employee_ids[n], t.id, yr, t.annual_days
        FROM leave_types t WHERE t.id = type_ids[type_idx]
        RETURNING id INTO new_id;
        balance_ids[n] := new_id;
        IF n <= 24 THEN
            INSERT INTO leave_balances(employee_id, leave_type_id, balance_year, allocated_days)
            SELECT employee_ids[n], t.id, yr, t.annual_days
            FROM leave_types t WHERE t.id = type_ids[1 + n % 3];
        END IF;
    END LOOP;

    FOR n IN 1..76 LOOP
        department_idx := CASE WHEN n > 60 THEN n - 60 ELSE 1 + (n - 1) % 48 END;
        position_title := CASE WHEN n = 1 THEN 'People Operations Director'
                               WHEN n <= 10 THEN divisions[n] || ' Manager'
                               ELSE titles[1 + (n - 11) % 6] END;
        INSERT INTO positions(position_code, title, department_id, reporting_position_id, is_active)
        VALUES ('WFDEMO_POS_' || lpad(n::text, 2, '0'), position_title, department_ids[department_idx],
                CASE WHEN n BETWEEN 2 AND 10 THEN position_ids[1]
                     WHEN n > 10 THEN position_ids[2 + (n - 11) % 9] END, n <= 74)
        RETURNING id INTO new_id;
        position_ids[n] := new_id;
    END LOOP;

    FOR n IN 1..60 LOOP
        INSERT INTO employee_position_history(employee_id, position_id, start_date)
        VALUES (employee_ids[n], position_ids[n], today - 90);
    END LOOP;
    FOR n IN 1..16 LOOP
        INSERT INTO employee_position_history(employee_id, position_id, start_date, end_date)
        VALUES (employee_ids[n], position_ids[60 + n], today - 170, today - 91);
    END LOOP;
    FOR n IN 61..64 LOOP
        INSERT INTO employee_position_history(employee_id, position_id, start_date, end_date)
        VALUES (employee_ids[n], position_ids[n], today - 365, today - 181);
    END LOOP;

    SELECT coalesce(max(version), 0) INTO workflow_base
    FROM approval_workflows WHERE workflow_code = 'DEFAULT_LEAVE';
    FOR n IN 1..50 LOOP
        INSERT INTO approval_workflows(workflow_code, version, name, is_active)
        VALUES ('DEFAULT_LEAVE', workflow_base + n, 'WFDEMO leave workflow ' || lpad(n::text, 2, '0'), false)
        RETURNING id INTO new_id;
        workflow_ids[n] := new_id;
        IF n % 2 = 1 THEN
            INSERT INTO approval_steps(workflow_id, step_order, step_name, approver_type)
            VALUES (new_id, 1, 'Manager review', 'DIRECT_MANAGER'),
                   (new_id, 2, 'HR approval', 'HR_ADMIN');
        ELSE
            INSERT INTO approval_steps(workflow_id, step_order, step_name, approver_type)
            VALUES (new_id, 1, 'HR approval', 'HR_ADMIN');
        END IF;
    END LOOP;

    FOR n IN 11..60 LOOP
        type_idx := 1 + (n - 1) % 3;
        request_state := CASE n % 4 WHEN 2 THEN 'APPROVED' WHEN 3 THEN 'REJECTED' ELSE 'PENDING' END;
        manager_state := CASE WHEN n % 4 = 0 THEN 'PENDING' ELSE 'APPROVED' END;
        hr_state := CASE n % 4 WHEN 0 THEN 'WAITING' WHEN 1 THEN 'PENDING' ELSE request_state END;
        request_date := greatest(make_date(yr, 1, 1), least(make_date(yr, 12, 31) - 2,
            CASE WHEN request_state = 'PENDING' THEN today + 4 + n % 10 ELSE today - 3 - n % 22 END));
        IF extract(isodow FROM request_date) > 5 THEN
            request_date := request_date + (8 - extract(isodow FROM request_date)::integer);
        END IF;
        manager_at := CASE WHEN manager_state = 'APPROVED' THEN (least(today, request_date) - 1)::timestamptz END;
        hr_at := CASE WHEN hr_state IN ('APPROVED', 'REJECTED') THEN manager_at + interval '2 hours' END;

        UPDATE leave_balances SET
            reserved_days = CASE WHEN request_state = 'PENDING' THEN 1 ELSE 0 END,
            consumed_days = CASE WHEN request_state = 'APPROVED' THEN 1 ELSE 0 END
        WHERE id = balance_ids[n];

        INSERT INTO leave_requests(employee_id, leave_type_id, balance_id, balance_year, workflow_id,
                                   start_date, end_date, working_days, reason, status, created_at)
        VALUES (employee_ids[n], type_ids[type_idx], balance_ids[n], yr, workflow_ids[1 + 2 * ((n - 11) % 25)],
                request_date, request_date, 1, 'Synthetic personal leave request', request_state,
                (least(today, request_date) - 2)::timestamptz)
        RETURNING id INTO request_id;

        INSERT INTO leave_request_steps(leave_request_id, step_order, step_name, approver_type,
                                        assigned_approver_id, status, acted_at)
        VALUES (request_id, 1, 'Manager review', 'DIRECT_MANAGER', manager_ids[n], manager_state, manager_at)
        RETURNING id INTO manager_step_id;
        INSERT INTO leave_request_steps(leave_request_id, step_order, step_name, approver_type, status, acted_at)
        VALUES (request_id, 2, 'HR approval', 'HR_ADMIN', hr_state, hr_at)
        RETURNING id INTO hr_step_id;

        IF manager_at IS NOT NULL THEN
            INSERT INTO approval_history(leave_request_id, request_step_id, approver_id, action, comment, acted_at)
            VALUES (request_id, manager_step_id, manager_ids[n], 'APPROVED', 'Coverage confirmed', manager_at);
        END IF;
        IF hr_at IS NOT NULL THEN
            INSERT INTO approval_history(leave_request_id, request_step_id, approver_id, action, comment, acted_at)
            VALUES (request_id, hr_step_id, employee_ids[1], hr_state,
                    CASE WHEN hr_state = 'REJECTED' THEN 'Sample coverage conflict' ELSE 'Balance verified' END, hr_at);
        END IF;
    END LOOP;

    FOR n IN 11..60 LOOP
        job_time := now() - make_interval(days => (60 - n) / 3, mins => 20 + (60 - n) % 3 * 10);
        INSERT INTO import_jobs(uploaded_by, original_filename, storage_key, status, total_rows,
                                successful_rows, failed_rows, created_at, started_at, completed_at)
        VALUES (hr_user_id, 'wfdemo-employees-' || lpad((n - 10)::text, 2, '0') || '.csv', 'wfdemo-completed-' || n,
                'COMPLETED_WITH_ERRORS', 2, 1, 1, job_time, job_time + interval '1 minute', job_time + interval '2 minutes')
        RETURNING id INTO job_id;

        INSERT INTO import_job_rows(job_id, row_number, original_data, status, imported_employee_id, processed_at)
        SELECT job_id, 2, jsonb_build_object('number', 2, 'wrongColumnCount', false, 'values', jsonb_build_object(
            'employeeId', e.employee_id, 'firstName', e.first_name, 'lastName', e.last_name, 'email', e.email,
            'dateOfJoining', e.date_of_joining::text, 'departmentId', e.department_id::text)),
            'SUCCESS', e.id, job_time + interval '90 seconds'
        FROM employees e WHERE e.id = employee_ids[n];

        INSERT INTO import_job_rows(job_id, row_number, original_data, status, processed_at)
        SELECT job_id, 3, jsonb_build_object('number', 3, 'wrongColumnCount', false, 'values', jsonb_build_object(
            'employeeId', e.employee_id, 'firstName', e.first_name, 'lastName', e.last_name, 'email', e.email,
            'dateOfJoining', e.date_of_joining::text, 'departmentId', e.department_id::text)),
            'FAILED', job_time + interval '2 minutes'
        FROM employees e WHERE e.id = employee_ids[n]
        RETURNING id INTO new_id;

        INSERT INTO import_errors(job_id, job_row_id, error_code, error_reason)
        VALUES (job_id, new_id, 'CONFLICT', 'Employee ID already exists');
    END LOOP;

    RAISE NOTICE 'Created WFDEMO sample records. Existing data and the active leave workflow were retained.';
END;
$seed$;

DO $queue$
DECLARE
    hr_user_id bigint;
    department_id bigint;
    job_id bigint;
    key text;
    csv text;
    n integer;
BEGIN
    IF current_setting('workforce_demo.include_queued') <> 'on' THEN
        RETURN;
    END IF;

    SELECT id INTO STRICT hr_user_id FROM users WHERE username = 'wfdemo_hr';
    SELECT id INTO STRICT department_id FROM departments WHERE department_code = 'WFDEMO_DEPT_01';
    FOR n IN 1..50 LOOP
        key := 'wfdemo-queued-' || n;
        IF EXISTS (SELECT 1 FROM import_jobs WHERE storage_key = key) THEN
            CONTINUE;
        END IF;
        INSERT INTO import_jobs(uploaded_by, original_filename, storage_key)
        VALUES (hr_user_id, key || '.csv', key)
        RETURNING id INTO job_id;
        csv := format(
            E'employeeId,firstName,lastName,email,dateOfJoining,departmentId\nWFDEMO_QUEUE_%s,Queued,Demo,wfdemo.queue.%s@example.com,%s,%s\n',
            lpad(n::text, 2, '0'), n, to_char(current_date, 'YYYY-MM-DD'), department_id
        );
        INSERT INTO import_job_payloads(job_id, content) VALUES (job_id, convert_to(csv, 'UTF8'));
    END LOOP;
END;
$queue$;
COMMIT;
