-- Players change almost every day. Free room on each page lets PostgreSQL reuse it instead of growing the table.
alter table career_player set (fillfactor = 60, autovacuum_vacuum_scale_factor = 0.05, autovacuum_vacuum_threshold = 500);
