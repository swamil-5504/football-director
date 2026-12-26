-- One row per human manager. A solo career has one seat; friends share a world with two to four.
create table seat (
    id bigserial primary key, career_id bigint not null references career on delete cascade, club_id bigint not null references club, manager_name text not null, manager_nationality text not null, style text not null, host boolean not null default false,
    -- Only a hash of the private key is kept. The host's own computer needs none.
    key_hash text unique, ready text check (ready in ('DAY', 'WEEK', 'NEXT_MATCH', 'SEASON_END')), away boolean not null default false,
    cohesion numeric(5,4) not null default 0.75, bonding numeric(5,4) not null default 0, upheaval numeric(5,4) not null default 0, preparation numeric(5,4) not null default 0, own_registration boolean not null default false,
    manager_reputation numeric(5,2), board_pressure numeric(5,4) not null default 0.35, club_since date, season_target int, academy_assistant boolean not null default true, unique (career_id, club_id)
);
insert into seat (career_id, club_id, manager_name, manager_nationality, style, host, cohesion, bonding, upheaval, preparation, own_registration, manager_reputation, board_pressure, club_since, season_target, academy_assistant)
    select id, club_id, manager_name, manager_nationality, style, true, cohesion, bonding, upheaval, preparation, own_registration, manager_reputation, board_pressure, club_since, season_target, academy_assistant from career;
alter table career drop column club_id, drop column manager_name, drop column manager_nationality, drop column style, drop column cohesion, drop column bonding, drop column upheaval, drop column preparation, drop column own_registration,
    drop column manager_reputation, drop column board_pressure, drop column club_since, drop column season_target, drop column academy_assistant;
-- places: how many people may manage a club here. league: friends get clubs from this competition only; empty means any league.
alter table career add column places int not null default 1 check (places between 1 and 4), add column join_code text unique, add column league int references competition;

-- What belongs to a manager rather than to the world.
alter table user_tactic add column seat_id bigint references seat on delete cascade;
update user_tactic t set seat_id = s.id from seat s where s.career_id = t.career_id;
alter table user_tactic alter column seat_id set not null;
drop index one_active_tactic;
create unique index one_active_tactic on user_tactic (seat_id) where active;

alter table set_piece_plan add column seat_id bigint references seat on delete cascade;
update set_piece_plan t set seat_id = s.id from seat s where s.career_id = t.career_id;
alter table set_piece_plan drop constraint set_piece_plan_pkey, alter column seat_id set not null, add primary key (seat_id), drop column career_id;

alter table training_choice add column seat_id bigint references seat on delete cascade;
update training_choice t set seat_id = s.id from seat s where s.career_id = t.career_id;
alter table training_choice drop constraint training_choice_pkey, alter column seat_id set not null, add primary key (seat_id, day), drop column career_id;

alter table match_plan add column seat_id bigint references seat on delete cascade;
update match_plan t set seat_id = s.id from seat s where s.career_id = t.career_id;
alter table match_plan drop constraint match_plan_pkey, alter column seat_id set not null, add primary key (seat_id, fixture_id), drop column career_id;

alter table dressing_event add column seat_id bigint references seat on delete cascade;
update dressing_event t set seat_id = s.id from seat s where s.career_id = t.career_id;
create index dressing_event_seat on dressing_event (seat_id, id desc);

-- News without a seat is public.
alter table news add column seat_id bigint references seat on delete cascade;
update news t set seat_id = s.id from seat s where s.career_id = t.career_id;

-- Two friends' matches can be in progress at once, and two friends can share one.
alter table live_match drop constraint live_match_pkey, add primary key (fixture_id);
create index live_match_career on live_match (career_id);
drop index news_once;
create unique index news_once on news (career_id, coalesce(seat_id, 0), kind, source) where journalist_id is not null;
alter table press_conference add column seat_id bigint references seat on delete cascade;
update press_conference t set seat_id = s.id from seat s where s.career_id = t.career_id;
alter table press_conference alter column seat_id set not null, drop constraint press_conference_career_id_fixture_id_stage_key, add unique (seat_id, fixture_id, stage);
-- Who applied for the job.
alter table vacancy add column seat_id bigint references seat on delete set null;
update vacancy v set seat_id = s.id from seat s where s.career_id = v.career_id and v.asked;
