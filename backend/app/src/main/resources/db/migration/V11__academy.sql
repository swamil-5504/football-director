-- Young players live here until they join a first team. All of them are invented.
create table prospect (
    id bigserial primary key, career_id bigint not null references career on delete cascade, club_id bigint not null references club, name text not null, nationality text not null, dob date not null, position text not null, foot text not null, height int not null,
    attributes jsonb not null, ability numeric(5,2) not null, potential numeric(5,2) not null, progress jsonb not null default '{}', since date not null, wage int not null default 0, contract_until date
);
create index prospect_club on prospect (career_id, club_id);
-- Buildings 0-1, and the day an extension opens.
alter table club_state add column academy numeric(4,3), add column academy_ready date;
-- Whether the youth coach offers contracts on the user's behalf.
alter table career add column academy_assistant boolean not null default true;
-- Players created during a career belong to it alone. Not called career_id, so that joins with career_player stay unambiguous.
alter table player add column only_career bigint references career on delete cascade;
create index player_career on player (only_career) where only_career is not null;
alter table career_player add column retiring boolean not null default false, add column retired boolean not null default false;
