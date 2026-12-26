-- A reserve side plays in the league pyramid below its first team: it cannot be promoted to join it and does not enter the cup.
alter table club add column parent_club_id bigint references club(id) on delete cascade;

insert into competition_officiating values ('ESP2', 1), ('ITA2', 1), ('FRA2', 1);

-- Simplified like the divisions above them.
insert into competition_registration_rules
    select replace(code, '1', '2'), rules from competition_registration_rules where code in ('ESP1', 'ITA1', 'FRA1');
