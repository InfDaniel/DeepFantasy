PRAGMA foreign_keys=ON;
BEGIN IMMEDIATE;

-- 12 本地视图
CREATE TABLE client_cache (
    id TEXT NOT NULL PRIMARY KEY,
    deployment TEXT NOT NULL,
    principal TEXT NOT NULL,
    room TEXT NOT NULL,
    cursor INTEGER NOT NULL CHECK (cursor>=0),
    view TEXT NOT NULL CHECK (json_valid(view)),
    anchor TEXT NULL,
    scroll INTEGER NOT NULL,
    draft TEXT NOT NULL,
    point TEXT NULL,
    UNIQUE (deployment,principal,room)
) STRICT;

-- 12 未确认发送
CREATE TABLE client_outbox (
    id TEXT NOT NULL PRIMARY KEY,
    cache_id TEXT NOT NULL REFERENCES client_cache(id),
    command TEXT NOT NULL,
    body TEXT NOT NULL CHECK (json_valid(body)),
    request_hash TEXT NOT NULL CHECK (length(request_hash)=64 AND request_hash NOT GLOB '*[^0-9a-f]*'),
    state TEXT NOT NULL CHECK (state IN ('QUEUED','SENT'))
) STRICT;
CREATE TABLE client_history (
    id TEXT NOT NULL PRIMARY KEY,
    cache_id TEXT NOT NULL REFERENCES client_cache(id),
    piece_id TEXT NOT NULL,
    piece TEXT NOT NULL CHECK(json_valid(piece)),
    UNIQUE(cache_id,piece_id)
) STRICT;
CREATE TABLE client_launch_intent (
    id TEXT NOT NULL PRIMARY KEY,
    deployment TEXT NOT NULL,
    principal TEXT NOT NULL,
    command TEXT NOT NULL CHECK (command IN ('room.randomCreate','room.randomRetry')),
    body TEXT NOT NULL CHECK (json_valid(body)),
    request_hash TEXT NOT NULL CHECK (length(request_hash)=64 AND request_hash NOT GLOB '*[^0-9a-f]*'),
    state TEXT NOT NULL CHECK (state IN ('QUEUED','SENT'))
) STRICT;
CREATE INDEX client_launch_by_identity ON client_launch_intent(deployment,principal);

CREATE TABLE client_preference (
    singleton INTEGER NOT NULL PRIMARY KEY CHECK (singleton=1),
    ui_locale TEXT NOT NULL CHECK (ui_locale IN ('zh-CN','en'))
) STRICT;
PRAGMA user_version=1;
COMMIT;
