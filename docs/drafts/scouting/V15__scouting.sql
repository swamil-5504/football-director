-- What a club's scouts are looking for, or the one player they follow.
create table scout_assignment (
    staff_id bigint primary key references staff(id) on delete cascade,
    career_id bigint not null references career(id) on delete cascade,
    club_id bigint not null references club(id),
    player_id bigint references player(id),
    brief jsonb,
    since date not null,
    check ((player_id is null) <> (brief is null))
);

-- How well a club knows other clubs' players beyond what everyone knows. 0-1.
create table player_knowledge (
    career_id bigint not null references career(id) on delete cascade,
    club_id bigint not null references club(id),
    player_id bigint not null references player(id),
    level numeric(5,4) not null,
    seen date not null,
    primary key (career_id, club_id, player_id)
);

-- A player a scout came across, with the brief that led there.
create table scout_report (
    career_id bigint not null references career(id) on delete cascade,
    club_id bigint not null references club(id),
    player_id bigint not null references player(id),
    scout text not null,
    brief jsonb,
    first_seen date not null,
    last_seen date not null,
    dismissed boolean not null default false,
    primary key (career_id, club_id, player_id)
);
