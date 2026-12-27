-- Sessions the squad has done since the last training report, and when that report came.
alter table seat add column report_sessions integer not null default 0, add column report_day date;

-- Each player's exact rating on their first training day here and when the present round of sessions began, and what the round before it changed.
create table training_rating (
    seat_id bigint not null references seat on delete cascade, player_id bigint not null references player on delete cascade,
    began numeric(7,4) not null, since numeric(7,4) not null, change numeric(7,4), primary key (seat_id, player_id)
);
