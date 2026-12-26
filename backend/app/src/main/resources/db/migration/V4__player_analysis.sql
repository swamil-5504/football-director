-- More of each match record, counted from the same events as the rest.
alter table player_match add column recoveries int not null default 0, add column errors int not null default 0, add column threat numeric(6,3) not null default 0,
    add column pressed_passes int not null default 0, add column pressed_completed int not null default 0;
