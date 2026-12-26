-- European competitions: a league phase, two-legged ties and a final, open to clubs of several countries.
alter table competition drop constraint competition_type_check;
alter table competition add constraint competition_type_check check (type in ('LEAGUE', 'CUP', 'EUROPE'));

insert into competition_officiating values ('ESP1', 1), ('ITA1', 1), ('FRA1', 1), ('UCL', 1), ('UEL', 1), ('UECL', 1);

-- Simplified: Spain and Italy limit players from outside Europe by nationality rules the data cannot prove, so only squad sizes and homegrown places are applied.
insert into competition_registration_rules values
    ('ESP1', '{"squad":25,"exemptAge":23,"otherMax":25,"homegrown":0,"nationals":0,"permit":0,"loansIn":7,"windows":[{"from":"07-01","to":"09-01"},{"from":"01-02","to":"02-02"}]}'),
    ('ITA1', '{"squad":25,"exemptAge":22,"otherMax":17,"homegrown":0,"nationals":0,"permit":0,"loansIn":6,"windows":[{"from":"07-01","to":"09-01"},{"from":"01-02","to":"02-02"}]}'),
    ('FRA1', '{"squad":0,"exemptAge":0,"otherMax":0,"homegrown":0,"nationals":0,"permit":0,"loansIn":7,"windows":[{"from":"07-01","to":"09-01"},{"from":"01-01","to":"02-02"}]}');

-- Which edition of the reference data this database holds.
create table reference_edition (edition int not null);
