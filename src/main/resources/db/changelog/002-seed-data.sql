--liquibase formatted sql

--changeset booking-service:002-seed-events-seats
INSERT INTO events (id, name, starts_at, created_at) VALUES
    (1, 'Symphony Concert', NOW() + INTERVAL '7 days', NOW()),
    (2, 'Tech Conference', NOW() + INTERVAL '14 days', NOW());

INSERT INTO seats (id, event_id, row_label, seat_number, price, status) VALUES
    (1, 1, 'A', 1, 1500, 'AVAILABLE'),
    (2, 1, 'A', 2, 1500, 'AVAILABLE'),
    (3, 1, 'A', 3, 1500, 'AVAILABLE'),
    (4, 1, 'A', 4, 1500, 'AVAILABLE'),
    (5, 1, 'A', 5, 1500, 'AVAILABLE'),
    (6, 1, 'B', 1, 1000, 'AVAILABLE'),
    (7, 1, 'B', 2, 1000, 'AVAILABLE'),
    (8, 1, 'B', 3, 1000, 'AVAILABLE'),
    (9, 1, 'B', 4, 1000, 'AVAILABLE'),
    (10, 1, 'B', 5, 1000, 'AVAILABLE'),
    (11, 2, 'A', 1, 2500, 'AVAILABLE'),
    (12, 2, 'A', 2, 2500, 'AVAILABLE'),
    (13, 2, 'A', 3, 2500, 'AVAILABLE'),
    (14, 2, 'B', 1, 2000, 'AVAILABLE'),
    (15, 2, 'B', 2, 2000, 'AVAILABLE');

SELECT setval(pg_get_serial_sequence('events', 'id'), COALESCE((SELECT MAX(id) FROM events), 1));
SELECT setval(pg_get_serial_sequence('seats', 'id'), COALESCE((SELECT MAX(id) FROM seats), 1));
