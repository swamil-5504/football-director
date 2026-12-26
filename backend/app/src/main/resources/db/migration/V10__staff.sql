-- The user's staff by name, and people looking for a job (no club). Other clubs' staff follow the standing of the club. All of them are invented.
create table staff (
    id bigserial primary key, career_id bigint not null references career on delete cascade, club_id bigint references club, name text not null, country text not null, born int not null, role text not null, skills jsonb not null, ambition numeric(3,2) not null,
    wage int not null default 0, since date not null, contract_until date
);
-- The place the board expected when it last met, so the end of the season is judged by what the user was told.
alter table career add column season_target int;
create index staff_club on staff (career_id, club_id);
