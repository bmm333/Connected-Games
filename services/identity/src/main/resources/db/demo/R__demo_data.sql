-- Demo users. Their password is "password123" in the local profile and a generated one on AWS (placeholder below).
-- The venues and the organization are the two bars of Gruppo Belvedere in catalog's demo data.
-- Like catalog, the demo goes in only when the first demo user is missing.

WITH new_users AS (
    INSERT INTO user_account (id, email, display_name, password_hash, player_id)
    SELECT u.id::uuid, u.email, u.display_name, u.password_hash, u.player_id::uuid
    FROM (VALUES
        ('e0000000-0000-4000-8000-000000000001', 'gestore@belvedere.example', 'Gestore Belvedere',
         '${demo-password-hash}', 'f0000000-0000-4000-8000-000000000001'),
        ('e0000000-0000-4000-8000-000000000002', 'giulia@example.com', 'Giulia Ferri',
         '${demo-password-hash}', 'f0000000-0000-4000-8000-000000000002'),
        ('e0000000-0000-4000-8000-000000000003', 'admin@connectedgames.example', 'Admin Piattaforma',
         '${demo-password-hash}', 'f0000000-0000-4000-8000-000000000003'),
        ('e0000000-0000-4000-8000-000000000004', 'giochi@connectedgames.example', 'Admin Giochi',
         '${demo-password-hash}', 'f0000000-0000-4000-8000-000000000004'),
        ('e0000000-0000-4000-8000-000000000005', 'gestore@trastevere.example', 'Gestore Trastevere',
         '${demo-password-hash}', 'f0000000-0000-4000-8000-000000000005')
    ) AS u (id, email, display_name, password_hash, player_id)
    WHERE NOT EXISTS (SELECT 1 FROM user_account WHERE id = 'e0000000-0000-4000-8000-000000000001')
    ON CONFLICT DO NOTHING
    RETURNING id
)
INSERT INTO user_role (user_id, position, role, venue_id, organization_id)
SELECT r.user_id::uuid, r.position, r.role, r.venue_id::uuid, r.organization_id::uuid
FROM (VALUES
    ('e0000000-0000-4000-8000-000000000001', 0, 'PLAYER', NULL, NULL),
    ('e0000000-0000-4000-8000-000000000001', 1, 'VENUE_MANAGER',
     'b0000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000001'),
    ('e0000000-0000-4000-8000-000000000001', 2, 'VENUE_MANAGER',
     'b0000000-0000-4000-8000-000000000003', 'a0000000-0000-4000-8000-000000000001'),
    ('e0000000-0000-4000-8000-000000000002', 0, 'PLAYER', NULL, NULL),
    ('e0000000-0000-4000-8000-000000000003', 0, 'PLATFORM_ADMIN', NULL, NULL),
    ('e0000000-0000-4000-8000-000000000004', 0, 'GAME_ADMIN', NULL, NULL),
    ('e0000000-0000-4000-8000-000000000005', 0, 'PLAYER', NULL, NULL),
    ('e0000000-0000-4000-8000-000000000005', 1, 'VENUE_MANAGER',
     'b0000000-0000-4000-8000-000000000003', 'a0000000-0000-4000-8000-000000000001')
) AS r (user_id, position, role, venue_id, organization_id)
JOIN new_users ON new_users.id = r.user_id::uuid
ON CONFLICT DO NOTHING;
