create table spike_item (
    id bigint generated always as identity primary key,
    name varchar(100) not null,
    quantity integer not null
);
