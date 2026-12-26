-- The next season starts when the managers say so.
alter table seat drop constraint seat_ready_check;
alter table seat add constraint seat_ready_check check (ready in ('DAY', 'WEEK', 'NEXT_MATCH', 'SEASON_END', 'NEW_SEASON'));
