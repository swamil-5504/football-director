-- Physical load, unfinished development and individual plans, as one document per player. Empty means a settled professional without a plan.
alter table career_player add column training jsonb not null default '{}';

-- What each player knows about each of the user's tactics, 0-1 per area.
create table tactic_understanding (
    tactic_id bigint not null references user_tactic on delete cascade, player_id bigint not null references player, levels jsonb not null, primary key (tactic_id, player_id)
);
insert into tactic_understanding
select t.id, p.player_id, (select jsonb_object_agg(a, t.familiarity) from unnest(array['FORMATION','DEFENSIVE_SHAPE','ATTACKING_SHAPE','PRESSING_TRIGGERS','DEFENSIVE_LINE','BUILD_UP','COUNTER_ATTACK','ROTATIONS','TRANSITIONS','SET_PIECES']) a)
from user_tactic t join career k on k.id = t.career_id join career_player p on p.career_id = k.id and p.club_id = k.club_id;

-- Days on which the manager replaced the coaches' plan.
create table training_choice (career_id bigint not null references career on delete cascade, day date not null, sessions jsonb not null, primary key (career_id, day));

-- What was actually done, for reports.
create table training_log (
    career_id bigint not null references career on delete cascade, day date not null, player_id bigint not null references player,
    attended numeric(5,4) not null, load numeric(6,4) not null, readiness numeric(5,4) not null, injured_in text, primary key (career_id, day, player_id)
);
