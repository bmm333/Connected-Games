-- Demo data for local development (same names as the design sample data).


INSERT INTO organization (id, name) VALUES
    ('a0000000-0000-4000-8000-000000000001', 'Gruppo Belvedere'),
    ('a0000000-0000-4000-8000-000000000002', 'Circolo Aurora APS')
ON CONFLICT (id) DO NOTHING;

INSERT INTO venue (id, organization_id, name, address, city, type) VALUES
    ('b0000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000001', 'Bar Belvedere', 'Via del Belvedere 12', 'Roma', 'PUBLIC'),
    ('b0000000-0000-4000-8000-000000000002', 'a0000000-0000-4000-8000-000000000002', 'Circolo Aurora', 'Corso Aurora 5', 'Torino', 'PUBLIC')
ON CONFLICT (id) DO NOTHING;

INSERT INTO game_type (id, name, mode, participants_per_side, points_to_win) VALUES
    ('c0000000-0000-4000-8000-000000000001', 'Calciobalilla', 'TEAM', 2, 10)
ON CONFLICT DO NOTHING;

INSERT INTO game_table (id, venue_id, game_type_id, name, qr_code, status)
SELECT t.id::uuid, t.venue_id::uuid, t.game_type_id::uuid, t.name, t.qr_code, t.status
FROM (VALUES
    ('d0000000-0000-4000-8000-000000000001', 'b0000000-0000-4000-8000-000000000001', 'c0000000-0000-4000-8000-000000000001', 'Calciobalilla verde - Tavolo 1', 'belvedere-t1', 'FREE'),
    ('d0000000-0000-4000-8000-000000000002', 'b0000000-0000-4000-8000-000000000001', 'c0000000-0000-4000-8000-000000000001', 'Calciobalilla verde - Tavolo 2', 'belvedere-t2', 'OCCUPIED'),
    ('d0000000-0000-4000-8000-000000000003', 'b0000000-0000-4000-8000-000000000001', 'c0000000-0000-4000-8000-000000000001', 'Calciobalilla verde - Tavolo 3', 'belvedere-t3', 'FREE'),
    ('d0000000-0000-4000-8000-000000000004', 'b0000000-0000-4000-8000-000000000001', 'c0000000-0000-4000-8000-000000000001', 'Calciobalilla verde - Tavolo 4', 'belvedere-t4', 'MAINTENANCE'),
    ('d0000000-0000-4000-8000-000000000005', 'b0000000-0000-4000-8000-000000000002', 'c0000000-0000-4000-8000-000000000001', 'Calciobalilla - Tavolo 1', 'aurora-t1', 'FREE')
) AS t (id, venue_id, game_type_id, name, qr_code, status)
JOIN venue ON venue.id = t.venue_id::uuid
JOIN game_type ON game_type.id = t.game_type_id::uuid
ON CONFLICT DO NOTHING;

INSERT INTO game_type_sensor (id, game_type_id, ordinal, name, kind, signal, side)
SELECT s.id::uuid, s.game_type_id::uuid, s.ordinal, s.name, s.kind, s.signal, s.side
FROM (VALUES
    ('e1000000-0000-4000-8000-000000000001', 'c0000000-0000-4000-8000-000000000001', 0, 'Gol rosso', 'IR', 'SCORE', 'RED'),
    ('e1000000-0000-4000-8000-000000000002', 'c0000000-0000-4000-8000-000000000001', 1, 'Gol blu', 'IR', 'SCORE', 'BLUE')
) AS s (id, game_type_id, ordinal, name, kind, signal, side)
JOIN game_type ON game_type.id = s.game_type_id::uuid
WHERE NOT EXISTS (
    SELECT 1 FROM game_type_sensor existing
    WHERE existing.game_type_id = s.game_type_id::uuid
      AND existing.id NOT IN ('e1000000-0000-4000-8000-000000000001', 'e1000000-0000-4000-8000-000000000002'))
ON CONFLICT DO NOTHING;
