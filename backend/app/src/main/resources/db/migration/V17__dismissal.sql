-- Set on the day the board lets a human manager go, and cleared when they take over another club. Time stands still in between.
alter table seat add column dismissed date, add column dismissal text;
