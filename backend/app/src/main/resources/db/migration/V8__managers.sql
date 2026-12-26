-- Every manager is invented. convictions holds character and reputation; a row without a club is looking for a job.
create table manager (
    id bigserial primary key, career_id bigint not null references career on delete cascade, club_id bigint references club, name text not null, convictions jsonb not null,
    since date not null, contract_until date, pressure numeric(5,4) not null default 0.35, retired boolean not null default false
);
create unique index one_manager on manager (career_id, club_id) where club_id is not null;
create table manager_history (
    id bigserial primary key, career_id bigint not null references career on delete cascade, manager_id bigint references manager on delete cascade, club_id bigint not null references club, since date not null, until date not null, reason text not null, note text not null default ''
);
create table vacancy (career_id bigint not null references career on delete cascade, club_id bigint not null references club, since date not null, fill_on date not null, offered boolean not null default false, asked boolean not null default false, primary key (career_id, club_id));
create table tactical_trend (career_id bigint not null references career on delete cascade, season_year int not null, philosophy text not null, managers int not null, success numeric(5,4) not null, primary key (career_id, season_year, philosophy));
alter table club_state add column identity jsonb;
-- The user's own standing. Reputation is on the clubs' scale.
alter table career add column manager_reputation numeric(5,2), add column board_pressure numeric(5,4) not null default 0.35, add column club_since date;
