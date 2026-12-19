-- Manual (this service does not run Flyway): apply once per environment, any time; safe to re-run.
-- One date-time format: every timestamp column becomes timestamptz (same 8 bytes, same index speed).
-- Existing values were written as UTC wall-clock time, so they are read in UTC. Idempotent.
-- One ALTER per table: each table and its indexes are rewritten once. Flyway's own table is left alone.
DO $$
DECLARE t record;
BEGIN
    FOR t IN
        SELECT c.table_name,
               string_agg(format('ALTER COLUMN %I TYPE timestamptz USING %I AT TIME ZONE %L',
                                 c.column_name, c.column_name, 'UTC'), ', ') AS alters
        FROM information_schema.columns c
        JOIN information_schema.tables tb
          ON tb.table_schema = c.table_schema AND tb.table_name = c.table_name AND tb.table_type = 'BASE TABLE'
        WHERE c.table_schema = current_schema()
          AND c.data_type = 'timestamp without time zone'
          AND c.table_name NOT LIKE 'flyway%'
        GROUP BY c.table_name
    LOOP
        EXECUTE format('ALTER TABLE %I %s', t.table_name, t.alters);
    END LOOP;
END
$$;
