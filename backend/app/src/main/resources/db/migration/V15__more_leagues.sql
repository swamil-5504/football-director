-- Fourteen more top divisions. Sweden's clubs have voted against video assistants.
insert into competition_officiating values
    ('NED1', 1), ('POR1', 1), ('BEL1', 1), ('TUR1', 1), ('SCO1', 1), ('AUT1', 1), ('SUI1', 1), ('GRE1', 1), ('DEN1', 1), ('NOR1', 1), ('SWE1', null), ('POL1', 1), ('CZE1', 1), ('CRO1', 1);

-- In small leagues clubs meet three or four times, so the same home match can return in a later round.
alter table fixture drop constraint fixture_season_id_stage_home_id_away_id_key,
    add constraint fixture_once_per_round unique (season_id, stage, round, home_id, away_id);
