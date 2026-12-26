-- Reference data: shared by every career, never changed by play.
create table data_source (
    id serial primary key, name text not null, url text not null, licence text not null, files text not null, fetched date
);
create table club (
    id bigserial primary key, external_id text not null unique, name text not null, code text not null, country text not null,
    stadium text, capacity int, founded int, primary_color text not null, secondary_color text not null, reputation numeric(5,2) not null default 0
);
create table player (
    id bigserial primary key, external_id text unique, name text not null, dob date not null, dob_source text not null default 'WIKIDATA', nationality text not null, nationality2 text,
    height int, weight int, foot text not null, foot_source text not null, positions text not null, positions_source text not null, shirt int, joined date, caps int not null default 0,
    source text not null check (source in ('WIKIDATA', 'GENERATED')), club_id bigint references club,
    ability numeric(5,2) not null, potential numeric(5,2) not null, attributes jsonb not null, attributes_source text not null
);
create index player_club on player (club_id);
create table competition (
    id serial primary key, code text not null unique, name text not null, country text not null, type text not null check (type in ('LEAGUE', 'CUP')),
    tier int, upper_id int references competition, lower_id int references competition, rules jsonb not null
);
create table initial_entry (competition_id int not null references competition, club_id bigint not null references club, primary key (competition_id, club_id));
create table initial_fixture (
    competition_id int not null references competition, round int not null, match_date date not null, match_time time not null,
    home_id bigint not null references club, away_id bigint not null references club, primary key (competition_id, home_id, away_id)
);

-- Freely licensed pictures, each with the credit its licence asks for.
create table media (
    kind text not null check (kind in ('PLAYER', 'BADGE', 'STADIUM')), owner text not null, file text not null, page text not null, author text not null, licence text not null, licence_url text not null default '', primary key (kind, owner)
);

-- Careers. Deleting one removes everything below it.
create table career (
    id bigserial primary key, name text not null, manager_name text not null, manager_nationality text not null, style text not null, club_id bigint not null references club,
    today date not null, season_year int not null, seed bigint not null, save_version int not null default 1, created_at timestamptz not null default now(), played_at timestamptz not null default now()
);
create table career_player (
    career_id bigint not null references career on delete cascade, player_id bigint not null references player, club_id bigint not null references club,
    shirt int, attributes jsonb not null, ability numeric(5,2) not null, potential numeric(5,2) not null,
    condition numeric(5,4) not null default 1 check (condition between 0 and 1), morale numeric(5,4) not null default 0.7 check (morale between 0 and 1),
    injury text, injured_until date, suspended_matches int not null default 0, season_yellows int not null default 0,
    contract_until date not null, wage int not null, value bigint not null, primary key (career_id, player_id)
);
create index career_player_club on career_player (career_id, club_id);
create table club_state (
    career_id bigint not null references career on delete cascade, club_id bigint not null references club, philosophy text not null, primary key (career_id, club_id)
);
create table user_tactic (
    id bigserial primary key, career_id bigint not null references career on delete cascade, name text not null, active boolean not null default false,
    tactic jsonb not null, starters bigint[] not null default '{}', bench bigint[] not null default '{}', familiarity numeric(5,4) not null default 0.6
);
create unique index one_active_tactic on user_tactic (career_id) where active;
create table news (
    id bigserial primary key, career_id bigint not null references career on delete cascade, news_date date not null, kind text not null, title text not null, body text not null default '', fixture_id bigint
);
create index news_career on news (career_id, id desc);

-- Competitions within a career.
create table competition_season (
    id bigserial primary key, career_id bigint not null references career on delete cascade, competition_id int not null references competition, season_year int not null, name text not null,
    start_date date not null, end_date date not null, status text not null check (status in ('SCHEDULED', 'ACTIVE', 'COMPLETED')), current_matchday int not null default 0, rules jsonb not null,
    winner_id bigint references club, unique (career_id, competition_id, season_year)
);
create table competition_registration (
    season_id bigint not null references competition_season on delete cascade, club_id bigint not null references club, status text not null default 'REGISTERED', primary key (season_id, club_id)
);
create table fixture (
    id bigserial primary key, season_id bigint not null references competition_season on delete cascade, stage text not null, round int not null, tie int not null default 0, leg int not null default 1,
    home_id bigint not null references club, away_id bigint not null references club, match_date date not null, match_time time not null, neutral boolean not null default false,
    status text not null default 'SCHEDULED' check (status in ('SCHEDULED', 'POSTPONED', 'CANCELLED', 'ABANDONED', 'COMPLETED')),
    check (home_id <> away_id), unique (season_id, stage, home_id, away_id)
);
create index fixture_date on fixture (season_id, match_date);
create index fixture_home on fixture (home_id, season_id);
create index fixture_away on fixture (away_id, season_id);
-- One row per fixture: the primary key is what makes awarding points twice impossible.
create table match_result (
    fixture_id bigint primary key references fixture on delete cascade, home_goals int not null check (home_goals >= 0), away_goals int not null check (away_goals >= 0),
    normal_home int not null, normal_away int not null, extra_time boolean not null default false, shootout_home int, shootout_away int,
    result_type text not null default 'PLAYED' check (result_type in ('PLAYED', 'ADMINISTRATIVE', 'ABANDONED_STANDS')), official_date date not null, revision int not null default 1,
    home_yellows int not null default 0, home_second_yellows int not null default 0, home_reds int not null default 0, away_yellows int not null default 0, away_second_yellows int not null default 0, away_reds int not null default 0,
    home_xg numeric(5,2), away_xg numeric(5,2)
);
create table result_correction (
    id bigserial primary key, fixture_id bigint not null references fixture on delete cascade, old_home int, old_away int, new_home int not null, new_away int not null, reason text not null, decided date not null
);
create table league_standing (
    season_id bigint not null references competition_season on delete cascade, club_id bigint not null references club, position int not null, shared boolean not null default false,
    played int not null, wins int not null, draws int not null, losses int not null, goals_for int not null, goals_against int not null, goal_difference int not null,
    sporting_points int not null, points_deducted int not null, points_added int not null, official_points int not null, clean_sheets int not null, fair_play int not null, form text not null,
    primary key (season_id, club_id), check (played = wins + draws + losses), check (goal_difference = goals_for - goals_against), check (official_points = sporting_points - points_deducted + points_added)
);
create table points_adjustment (
    id bigserial primary key, season_id bigint not null references competition_season on delete cascade, club_id bigint not null references club, points int not null check (points <> 0),
    reason text not null, authority text not null, decided date not null, status text not null check (status in ('ACTIVE', 'SUSPENDED', 'UNDER_APPEAL', 'REVERSED'))
);
create table season_history (
    season_id bigint not null references competition_season on delete cascade, club_id bigint not null references club, final_position int not null, played int not null, wins int not null, draws int not null, losses int not null,
    goals_for int not null, goals_against int not null, points int not null, points_deducted int not null, champion boolean not null, promoted boolean not null, relegated boolean not null, qualification text, route text,
    primary key (season_id, club_id)
);
-- The archive is permanent: finished seasons cannot be rewritten by later play.
create function keep_history() returns trigger language plpgsql as $$ begin raise exception 'season history is permanent'; end $$;
create trigger season_history_permanent before update on season_history for each row execute function keep_history();
create table season_award (
    season_id bigint not null references competition_season on delete cascade, kind text not null, rank int not null, player_id bigint not null references player, club_id bigint not null references club, total int not null, primary key (season_id, kind, rank)
);

-- Match records.
create table match_detail (
    fixture_id bigint primary key references fixture on delete cascade, seed bigint not null, home_stats jsonb not null, away_stats jsonb not null,
    home_sheet jsonb, away_sheet jsonb, tracks jsonb, commands jsonb
);
create table match_event (
    fixture_id bigint not null references fixture on delete cascade, seq int not null, period int not null, second numeric(7,1) not null, side int not null, type text not null, outcome text not null,
    player_id bigint, other_id bigint, x numeric(4,1) not null, y numeric(4,1) not null, end_x numeric(4,1) not null, end_y numeric(4,1) not null, xg numeric(4,3) not null, pressure numeric(3,2) not null, detail text not null default '',
    primary key (fixture_id, seq)
);
create table player_match (
    fixture_id bigint not null references fixture on delete cascade, season_id bigint not null references competition_season on delete cascade, player_id bigint not null references player, club_id bigint not null references club,
    started boolean not null, minutes int not null, rating numeric(3,1) not null, goals int not null, assists int not null, xg numeric(5,2) not null, xa numeric(5,2) not null, shots int not null, shots_on_target int not null, key_passes int not null,
    passes int not null, passes_completed int not null, progressive_passes int not null, progressive_carries int not null, dribbles int not null, dribbles_completed int not null,
    tackles int not null, interceptions int not null, clearances int not null, aerials int not null, aerials_won int not null, yellows int not null, reds int not null, saves int not null, conceded int not null,
    goals_prevented numeric(5,2) not null, distance numeric(5,2) not null, primary key (fixture_id, player_id)
);
create index player_match_player on player_match (player_id, season_id);
create index player_match_season on player_match (season_id, goals desc);
create table live_match (
    career_id bigint primary key references career on delete cascade, fixture_id bigint not null references fixture on delete cascade, seed bigint not null, context jsonb not null, home_sheet jsonb not null, away_sheet jsonb not null,
    commands jsonb not null, step int not null
);
