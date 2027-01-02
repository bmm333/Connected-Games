-- Demo data for local development (same names as the design sample data).

WITH new_organizations AS (
    INSERT INTO organization (id, name) VALUES
        ('a0000000-0000-4000-8000-000000000001', 'Gruppo Belvedere'),
        ('a0000000-0000-4000-8000-000000000002', 'Circolo Aurora APS')
    ON CONFLICT DO NOTHING
    RETURNING id
), new_venues AS (
    INSERT INTO venue (id, organization_id, name, address, city, type)
    SELECT v.id::uuid, v.organization_id::uuid, v.name, v.address, v.city, v.type
    FROM (VALUES
        ('b0000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000001', 'Bar Belvedere', 'Via del Belvedere 12', 'Roma', 'PUBLIC'),
        ('b0000000-0000-4000-8000-000000000002', 'a0000000-0000-4000-8000-000000000002', 'Circolo Aurora', 'Corso Aurora 5', 'Torino', 'PUBLIC'),
        ('b0000000-0000-4000-8000-000000000003', 'a0000000-0000-4000-8000-000000000001', 'Bar Belvedere Trastevere', 'Via della Lungaretta 20', 'Roma', 'PUBLIC')
    ) AS v (id, organization_id, name, address, city, type)
    JOIN new_organizations ON new_organizations.id = v.organization_id::uuid
    ON CONFLICT DO NOTHING
    RETURNING id
), new_game_types AS (
    INSERT INTO game_type (id, name, mode, participants_per_side, points_to_win)
    SELECT 'c0000000-0000-4000-8000-000000000001'::uuid, 'Calciobalilla', 'INDIVIDUAL', 1, 10
    WHERE EXISTS (SELECT 1 FROM new_organizations)
    ON CONFLICT DO NOTHING
    RETURNING id
), new_tables AS (
    INSERT INTO game_table (id, venue_id, game_type_id, name, qr_code, status)
    SELECT t.id::uuid, t.venue_id::uuid, t.game_type_id::uuid, t.name, t.qr_code, t.status
    FROM (VALUES
        ('d0000000-0000-4000-8000-000000000001', 'b0000000-0000-4000-8000-000000000001', 'c0000000-0000-4000-8000-000000000001', 'Calciobalilla verde - Tavolo 1', 'belvedere-t1', 'FREE'),
        ('d0000000-0000-4000-8000-000000000002', 'b0000000-0000-4000-8000-000000000001', 'c0000000-0000-4000-8000-000000000001', 'Calciobalilla verde - Tavolo 2', 'belvedere-t2', 'OCCUPIED'),
        ('d0000000-0000-4000-8000-000000000003', 'b0000000-0000-4000-8000-000000000001', 'c0000000-0000-4000-8000-000000000001', 'Calciobalilla verde - Tavolo 3', 'belvedere-t3', 'FREE'),
        ('d0000000-0000-4000-8000-000000000004', 'b0000000-0000-4000-8000-000000000001', 'c0000000-0000-4000-8000-000000000001', 'Calciobalilla verde - Tavolo 4', 'belvedere-t4', 'MAINTENANCE'),
        ('d0000000-0000-4000-8000-000000000005', 'b0000000-0000-4000-8000-000000000002', 'c0000000-0000-4000-8000-000000000001', 'Calciobalilla - Tavolo 1', 'aurora-t1', 'FREE'),
        ('d0000000-0000-4000-8000-000000000006', 'b0000000-0000-4000-8000-000000000003', 'c0000000-0000-4000-8000-000000000001', 'Calciobalilla - Tavolo 1', 'trastevere-t1', 'FREE')
    ) AS t (id, venue_id, game_type_id, name, qr_code, status)
    JOIN new_venues ON new_venues.id = t.venue_id::uuid
    WHERE t.game_type_id::uuid IN (SELECT id FROM new_game_types UNION SELECT id FROM game_type)
    ON CONFLICT DO NOTHING
    RETURNING id
)
INSERT INTO game_type_sensor (id, game_type_id, ordinal, name, kind, signal, side)
SELECT s.id::uuid, s.game_type_id::uuid, s.ordinal, s.name, s.kind, s.signal, s.side
FROM (VALUES
    ('e1000000-0000-4000-8000-000000000001', 'c0000000-0000-4000-8000-000000000001', 0, 'Gol rosso', 'IR', 'SCORE', 'RED'),
    ('e1000000-0000-4000-8000-000000000002', 'c0000000-0000-4000-8000-000000000001', 1, 'Gol blu', 'IR', 'SCORE', 'BLUE')
) AS s (id, game_type_id, ordinal, name, kind, signal, side)
JOIN new_game_types ON new_game_types.id = s.game_type_id::uuid
ON CONFLICT DO NOTHING;
