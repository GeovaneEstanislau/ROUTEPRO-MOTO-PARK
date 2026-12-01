CREATE TABLE IF NOT EXISTS public.community_parking_points (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    client_point_id text NOT NULL UNIQUE,
    device_pseudonym uuid NOT NULL,
    title text NOT NULL,
    parking_type text NOT NULL,
    notes text,
    latitude double precision NOT NULL,
    longitude double precision NOT NULL,
    status text NOT NULL DEFAULT 'UNDER_REVIEW',
    created_at timestamptz NOT NULL DEFAULT now(),
    source_type text NOT NULL DEFAULT 'COMMUNITY',
    CONSTRAINT community_parking_points_client_point_id_nonempty
        CHECK (btrim(client_point_id) <> ''),
    CONSTRAINT community_parking_points_title_nonempty
        CHECK (btrim(title) <> ''),
    CONSTRAINT community_parking_points_parking_type_valid
        CHECK (parking_type IN (
            'ROTARY',
            'FREE_PERMANENT',
            'DEDICATED_MOTOFRETE',
            'MIXED',
            'OTHER'
        )),
    CONSTRAINT community_parking_points_brazil_bounds
        CHECK (
            latitude BETWEEN -34.5 AND 5.5
            AND longitude BETWEEN -74.5 AND -34.0
        ),
    CONSTRAINT community_parking_points_status_valid
        CHECK (status IN ('UNDER_REVIEW', 'VERIFIED', 'REJECTED')),
    CONSTRAINT community_parking_points_source_community
        CHECK (source_type = 'COMMUNITY')
);

CREATE INDEX IF NOT EXISTS community_parking_points_latitude_longitude_idx
    ON public.community_parking_points (latitude, longitude);

CREATE INDEX IF NOT EXISTS community_parking_points_status_idx
    ON public.community_parking_points (status);

ALTER TABLE public.community_parking_points ENABLE ROW LEVEL SECURITY;

REVOKE ALL ON TABLE public.community_parking_points FROM PUBLIC;
REVOKE UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER
    ON TABLE public.community_parking_points
    FROM anon, authenticated;
GRANT SELECT, INSERT ON TABLE public.community_parking_points TO anon, authenticated;

DROP POLICY IF EXISTS community_parking_points_public_insert
    ON public.community_parking_points;
CREATE POLICY community_parking_points_public_insert
    ON public.community_parking_points
    FOR INSERT
    TO anon, authenticated
    WITH CHECK (
        btrim(client_point_id) <> ''
        AND device_pseudonym IS NOT NULL
        AND btrim(title) <> ''
        AND parking_type IN (
            'ROTARY',
            'FREE_PERMANENT',
            'DEDICATED_MOTOFRETE',
            'MIXED',
            'OTHER'
        )
        AND latitude BETWEEN -34.5 AND 5.5
        AND longitude BETWEEN -74.5 AND -34.0
        AND status = 'UNDER_REVIEW'
        AND source_type = 'COMMUNITY'
    );

DROP POLICY IF EXISTS community_parking_points_read_verified_or_own
    ON public.community_parking_points;
CREATE POLICY community_parking_points_read_verified_or_own
    ON public.community_parking_points
    FOR SELECT
    TO anon, authenticated
    USING (
        status = 'VERIFIED'
        OR device_pseudonym::text =
            nullif(current_setting('request.headers', true)::jsonb ->> 'x-device-pseudonym', '')
    );
