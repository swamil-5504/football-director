-- How each player of the user's club feels. Empty means no history yet.
alter table career_player add column mind jsonb not null default '{}';

-- cohesion and bonding: 0-1; upheaval: how much of the tactic changed lately.
alter table career add column cohesion numeric(5,4) not null default 0.75, add column bonding numeric(5,4) not null default 0, add column upheaval numeric(5,4) not null default 0;

-- What has happened between two players, on top of their natural chemistry.
create table bond (
    career_id bigint not null references career on delete cascade, a bigint not null references player, b bigint not null references player, adjust numeric(5,4) not null, primary key (career_id, a, b), check (a < b)
);
create table dressing_event (
    id bigserial primary key, career_id bigint not null references career on delete cascade, day date not null, kind text not null, player_id bigint not null references player, other_id bigint references player, title text not null, body text not null
);
create index dressing_event_career on dressing_event (career_id, id desc);
