create extension if not exists pgcrypto;

create table if not exists member_pgcrypto (
    id bigint primary key,
    name varchar(50) not null,
    birth_date_enc bytea not null
);

create table if not exists member_aes (
    id bigint primary key,
    name varchar(50) not null,
    birth_date_enc bytea not null
);

alter table member_aes add column if not exists birth_year_hmac bytea;

create index if not exists idx_member_aes_birth_year_hmac on member_aes (birth_year_hmac, id);
