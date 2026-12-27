-- Every manager has their own date. The career's date is that of whoever is furthest ahead: up to there the rest of the world has played.
alter table seat add column today date;
update seat s set today = c.today, ready = null from career c where c.id = s.career_id;
alter table seat alter column today set not null;

-- What a manager who is behind may see. Reading with "seen" first in the search path shows the world as it was on the day fd.day for the seat fd.seat:
-- no later results, tables, draws, winners or news. The columns are those of the real tables, in the same order.
create table seen_standing (seat_id bigint not null references seat on delete cascade, like league_standing);
alter table seen_standing add primary key (seat_id, season_id, club_id);
-- Which day and results the seat's tables were worked out for.
alter table seat add column seen text;

create schema seen;
create function seen.day() returns date language sql stable as $$ select current_setting('fd.day')::date $$;

create view seen.fixture as
    select f.id, f.season_id, f.stage, f.round, f.tie, f.leg, f.home_id, f.away_id, f.match_date, f.match_time, f.neutral, case when f.match_date > seen.day() and f.status = 'COMPLETED' then 'SCHEDULED' else f.status end status
    from public.fixture f
    -- A later cup round is only known once the round before it has been played.
    where f.match_date <= seen.day() or f.stage = 'LEAGUE' or not exists (select 1 from public.fixture b where b.season_id = f.season_id and b.match_date > seen.day()
        and (b.stage = 'LEAGUE' or b.stage = f.stage and b.round < f.round or b.stage = 'SEMI' and f.stage = 'FINAL'));
create view seen.match_result as select r.* from public.match_result r where exists (select 1 from public.fixture f where f.id = r.fixture_id and f.match_date <= seen.day());
create view seen.player_match as select r.* from public.player_match r where exists (select 1 from public.fixture f where f.id = r.fixture_id and f.match_date <= seen.day());
create view seen.match_detail as select r.* from public.match_detail r where exists (select 1 from public.fixture f where f.id = r.fixture_id and f.match_date <= seen.day());
create view seen.match_event as select r.* from public.match_event r where exists (select 1 from public.fixture f where f.id = r.fixture_id and f.match_date <= seen.day());
create view seen.news as select n.* from public.news n where n.news_date <= seen.day() or n.seat_id = current_setting('fd.seat')::bigint;
create view seen.league_standing as
    select season_id, club_id, position, shared, played, wins, draws, losses, goals_for, goals_against, goal_difference, sporting_points, points_deducted, points_added, official_points, clean_sheets, fair_play, form
    from public.seen_standing where seat_id = current_setting('fd.seat')::bigint
    union all
    -- Earlier seasons are over for everybody.
    select t.* from public.league_standing t where not exists (select 1 from public.seen_standing x where x.seat_id = current_setting('fd.seat')::bigint and x.season_id = t.season_id);
create view seen.competition_season as
    select s.id, s.career_id, s.competition_id, s.season_year, s.name, s.start_date, s.end_date, case when later.is then 'ACTIVE' else s.status end status,
        case when later.is then coalesce((select max(f.round) from public.fixture f where f.season_id = s.id and f.stage = 'LEAGUE' and f.status = 'COMPLETED' and f.match_date <= seen.day()), 0) else s.current_matchday end current_matchday,
        s.rules, case when later.is then null else s.winner_id end winner_id
    from public.competition_season s cross join lateral (select exists (select 1 from public.fixture f where f.season_id = s.id and f.match_date > seen.day()) as is) later;
create view seen.season_history as select h.* from public.season_history h where not exists (select 1 from public.fixture f where f.season_id = h.season_id and f.match_date > seen.day());
create view seen.season_award as select a.* from public.season_award a where not exists (select 1 from public.fixture f where f.season_id = a.season_id and f.match_date > seen.day());
