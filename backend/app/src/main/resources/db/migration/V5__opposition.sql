-- What an observer could note about each team in a match; kept for every match so that any club can be scouted.
alter table match_detail add column home_pattern jsonb, add column away_pattern jsonb;

-- Opponent-specific training since the last match, 0-1.
alter table career add column preparation numeric(5,4) not null default 0;

-- The report the manager had before the match and what was decided. Kept for the review afterwards.
create table match_plan (
    career_id bigint not null references career on delete cascade, fixture_id bigint not null references fixture on delete cascade, moves text[] not null default '{}', mark_player bigint references player,
    report jsonb not null, made date not null, primary key (career_id, fixture_id)
);
