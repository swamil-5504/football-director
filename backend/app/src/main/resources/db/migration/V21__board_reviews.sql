-- What the board of a human manager's club decided at each review. A final warning stands until the next one.
create table board_review (
    id bigserial primary key, seat_id bigint not null references seat on delete cascade, club_id bigint not null references club, day date not null,
    verdict text not null check (verdict in ('DELIGHTED', 'SATISFIED', 'CONCERNED', 'IMPATIENT', 'FINAL_WARNING', 'DISMISSED')), position int not null, expected int not null, form text not null
);
create index board_review_seat on board_review (seat_id, id desc);
alter table seat add column final_warning date;
-- Whose earlier job it was, for the trophy cabinet. In careers with one human there is no doubt.
alter table manager_history add column seat_id bigint references seat on delete cascade;
update manager_history h set seat_id = s.id from seat s where h.manager_id is null and s.career_id = h.career_id and (select count(*) from seat x where x.career_id = h.career_id) = 1;
