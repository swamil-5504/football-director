-- Officials, conditions, attendance and the referee's decisions.
alter table match_detail add column occasion jsonb;

-- Video review is a choice of each competition: from which round on, or null for never.
create table competition_officiating (code text primary key, var_from_round int);
insert into competition_officiating values ('ENG1', 1), ('ENG2', null), ('GER1', 1), ('GER2', 1), ('ENGCUP', 3), ('GERCUP', 3);

create table set_piece_plan (career_id bigint primary key references career on delete cascade, plan jsonb not null);
