-- How each club's supporters feel, 0-1 with about .55 as neutral, and what a ticket costs compared with the usual price.
alter table club_state add column mood numeric(5,4) not null default 0.55, add column manager_standing numeric(5,4) not null default 0.55, add column ticket numeric(3,2) not null default 1;
-- The price on the day, so later changes do not rewrite past income.
alter table match_detail add column ticket numeric(3,2) not null default 1;
-- Journalists and their publications are invented.
create table journalist (
    id bigserial primary key, career_id bigint not null references career on delete cascade, country text not null, name text not null, publication text not null, reputation numeric(3,2) not null, favourite text not null, manner text not null,
    club_id bigint references club, relation numeric(4,3) not null default 0
);
create index journalist_career on journalist (career_id, country);
-- What a story is based on, such as fixture:12, deal:7 or player:33. Stories with the same kind and source appear once.
alter table news add column source text, add column journalist_id bigint references journalist on delete set null, add column club_id bigint references club;
create unique index news_once on news (career_id, kind, source) where journalist_id is not null;
create table press_conference (
    id bigserial primary key, career_id bigint not null references career on delete cascade, fixture_id bigint not null references fixture on delete cascade, stage text not null check (stage in ('BEFORE', 'AFTER')), day date not null,
    questions jsonb not null, answers jsonb, unique (career_id, fixture_id, stage)
);
