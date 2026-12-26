-- A player without a club is a free agent. While on loan, club_id is where they play and parent_id who owns the contract.
alter table career_player alter column club_id drop not null;
alter table career_player add column joined date, add column agent_id bigint, add column parent_id bigint references club, add column terms jsonb not null default '{}',
    add column listed text not null default 'NO' check (listed in ('NO', 'SALE', 'LOAN')), add column registered boolean not null default true,
    add column sell_on numeric(4,3) not null default 0, add column sell_on_club bigint references club;
alter table career add column own_registration boolean not null default false;

-- Agents are invented. relation runs -1 to 1.
create table agent (
    id bigserial primary key, career_id bigint not null references career on delete cascade, name text not null, reputation numeric(4,3) not null, skill numeric(4,3) not null, greed numeric(4,3) not null, style text not null
);
create index agent_career on agent (career_id);
create table agent_club (career_id bigint not null references career on delete cascade, agent_id bigint not null references agent on delete cascade, club_id bigint not null references club, relation numeric(4,3) not null, primary key (agent_id, club_id));

-- Budgets are what the board allows; the balance is the money that is there. It always equals the opening entry plus the ledger.
create table club_finance (
    career_id bigint not null references career on delete cascade, club_id bigint not null references club, balance bigint not null, transfer_budget bigint not null, wage_budget bigint not null, income bigint not null, settled date not null, primary key (career_id, club_id)
);
create table ledger (
    id bigserial primary key, career_id bigint not null references career on delete cascade, club_id bigint not null references club, day date not null, kind text not null, amount bigint not null, player_id bigint references player, note text not null default ''
);
create index ledger_club on ledger (career_id, club_id, day);
-- Later instalments (due) and add-ons (matches needed since a date).
create table payment_due (
    id bigserial primary key, career_id bigint not null references career on delete cascade, payer bigint not null references club, receiver bigint not null references club, player_id bigint not null references player, amount bigint not null, due date, matches int, since date not null
);
create table deal (
    id bigserial primary key, career_id bigint not null references career on delete cascade, player_id bigint not null references player, seller bigint references club, buyer bigint not null references club,
    kind text not null check (kind in ('TRANSFER', 'LOAN', 'FREE', 'RENEWAL')), stage text not null check (stage in ('OFFER', 'COUNTERED', 'NEGOTIATION', 'AGREEMENT', 'COMPLETED', 'COLLAPSED')),
    offer jsonb, loan jsonb, asking bigint, demand jsonb, terms jsonb, rounds int not null default 0, score double precision not null default 0, created date not null, changed date not null, respond_on date not null, reason text not null default ''
);
create index deal_open on deal (career_id, stage);
create table loan (
    id bigserial primary key, career_id bigint not null references career on delete cascade, player_id bigint not null references player, parent bigint not null references club, club bigint not null references club,
    since date not null, until date not null, terms jsonb not null, ended date, outcome text
);
create table rumour (
    id bigserial primary key, career_id bigint not null references career on delete cascade, day date not null, deal_id bigint references deal on delete cascade, player_id bigint not null references player, stage text not null, title text not null, body text not null, certainty numeric(3,2) not null
);
create index rumour_career on rumour (career_id, id desc);

-- Registration and windows per competition. English lists have places for 25, at most 17 of them not homegrown; German clubs need home-trained and German players instead.
create table competition_registration_rules (code text primary key, rules jsonb not null);
insert into competition_registration_rules values
    ('ENG1', '{"squad":25,"exemptAge":21,"otherMax":17,"homegrown":0,"nationals":0,"permit":12,"loansIn":2,"windows":[{"from":"07-01","to":"09-01"},{"from":"01-01","to":"02-02"}]}'),
    ('ENG2', '{"squad":25,"exemptAge":21,"otherMax":17,"homegrown":0,"nationals":0,"permit":12,"loansIn":5,"windows":[{"from":"07-01","to":"09-01"},{"from":"01-01","to":"02-02"}]}'),
    ('GER1', '{"squad":0,"exemptAge":0,"otherMax":0,"homegrown":8,"nationals":12,"permit":0,"loansIn":0,"windows":[{"from":"07-01","to":"09-01"},{"from":"01-01","to":"02-02"}]}'),
    ('GER2', '{"squad":0,"exemptAge":0,"otherMax":0,"homegrown":8,"nationals":12,"permit":0,"loansIn":0,"windows":[{"from":"07-01","to":"09-01"},{"from":"01-01","to":"02-02"}]}');
