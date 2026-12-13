PRAGMA foreign_keys=ON;
BEGIN IMMEDIATE;

-- 01 安装实例
CREATE TABLE host_node (
    id TEXT NOT NULL PRIMARY KEY,
    label TEXT NOT NULL,
    key_ref TEXT NOT NULL,
    spki_hash TEXT NOT NULL CHECK (length(spki_hash)=64 AND spki_hash NOT GLOB '*[^0-9a-f]*'),
    protocol_min INTEGER NOT NULL CHECK (protocol_min>=0),
    protocol_max INTEGER NOT NULL CHECK (protocol_max>=0),
    UNIQUE (spki_hash)
) STRICT;

-- 01 部署内身份
CREATE TABLE principal (
    id TEXT NOT NULL PRIMARY KEY,
    nickname TEXT NOT NULL,
    created_ms INTEGER NOT NULL CHECK (created_ms>=0)
) STRICT;

-- 01 设备认证
CREATE TABLE device_auth (
    id TEXT NOT NULL PRIMARY KEY,
    principal_id TEXT NOT NULL REFERENCES principal(id),
    token_hash TEXT NOT NULL CHECK (length(token_hash)=64 AND token_hash NOT GLOB '*[^0-9a-f]*'),
    issued_ms INTEGER NOT NULL CHECK (issued_ms>=0),
    expires_ms INTEGER NOT NULL CHECK (expires_ms>=0),
    revoked_ms INTEGER NULL CHECK (revoked_ms>=0),
    UNIQUE (token_hash)
) STRICT;

-- 01 单次迁移码
CREATE TABLE recovery_ticket (
    id TEXT NOT NULL PRIMARY KEY,
    principal_id TEXT NOT NULL REFERENCES principal(id),
    code_hash TEXT NOT NULL CHECK (length(code_hash)=64 AND code_hash NOT GLOB '*[^0-9a-f]*'),
    expires_ms INTEGER NOT NULL CHECK (expires_ms>=0),
    used_ms INTEGER NULL CHECK (used_ms>=0),
    UNIQUE (code_hash)
) STRICT;

-- 01 入局凭证
CREATE TABLE invite (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    token_hash TEXT NOT NULL CHECK (length(token_hash)=64 AND token_hash NOT GLOB '*[^0-9a-f]*'),
    expires_ms INTEGER NOT NULL CHECK (expires_ms>=0),
    remaining INTEGER NOT NULL CHECK (remaining>=0),
    revoked_ms INTEGER NULL CHECK (revoked_ms>=0),
    UNIQUE (token_hash)
) STRICT;

-- 02 资产授权
CREATE TABLE asset_grant (
    id TEXT NOT NULL PRIMARY KEY,
    asset_key TEXT NOT NULL,
    principal_id TEXT NOT NULL REFERENCES principal(id),
    permission TEXT NOT NULL CHECK (permission IN ('READ','EDIT','PUBLISH','REUSE','DISTRIBUTE')),
    revoked_ms INTEGER NULL CHECK (revoked_ms>=0),
    UNIQUE (asset_key,principal_id,permission)
) STRICT;

-- 02 来源
CREATE TABLE source_asset (
    id TEXT NOT NULL PRIMARY KEY,
    owner_id TEXT NOT NULL REFERENCES principal(id),
    kind TEXT NOT NULL CHECK (kind IN ('TEXT','MARKDOWN','PROMPT','MANUAL','PACK','EPUB','DOCX','PDF','AI_RANDOM')),
    blob_hash TEXT NULL CHECK (length(blob_hash)=64 AND blob_hash NOT GLOB '*[^0-9a-f]*'),
    license TEXT NOT NULL,
    created_ms INTEGER NOT NULL CHECK (created_ms>=0)
) STRICT;

-- 02 来源切片
CREATE TABLE fragment (
    id TEXT NOT NULL PRIMARY KEY,
    source_id TEXT NOT NULL REFERENCES source_asset(id),
    ordinal INTEGER NOT NULL CHECK (ordinal>=0),
    locator TEXT NOT NULL,
    start_byte INTEGER NOT NULL CHECK (start_byte>=0),
    end_byte INTEGER NOT NULL CHECK (end_byte>=0),
    digest TEXT NOT NULL CHECK (length(digest)=64 AND digest NOT GLOB '*[^0-9a-f]*'),
    UNIQUE (source_id,ordinal),
    CHECK (end_byte>=start_byte)
) STRICT;

-- 02 可编辑世界
CREATE TABLE world_draft (
    id TEXT NOT NULL PRIMARY KEY,
    parent_world_id TEXT NULL REFERENCES world_version(id),
    owner_id TEXT NOT NULL REFERENCES principal(id),
    source_id TEXT NOT NULL REFERENCES source_asset(id),
    revision INTEGER NOT NULL CHECK (revision>=0),
    state TEXT NOT NULL CHECK (state IN ('DRAFT','REVIEW','READY','PUBLISHED')),
    archived INTEGER NOT NULL DEFAULT 0 CHECK (archived IN (0,1)),
    cards TEXT NOT NULL CHECK (json_valid(cards)),
    locked TEXT NOT NULL CHECK (json_valid(locked)),
    history TEXT NOT NULL CHECK (json_valid(history)),
    issues TEXT NOT NULL CHECK (json_valid(issues))
) STRICT;

-- 02 固定世界
CREATE TABLE world_version (
    id TEXT NOT NULL PRIMARY KEY,
    world_key TEXT NOT NULL,
    version_no INTEGER NOT NULL CHECK (version_no>=0),
    owner_id TEXT NOT NULL REFERENCES principal(id),
    source_id TEXT NOT NULL REFERENCES source_asset(id),
    digest TEXT NOT NULL CHECK (length(digest)=64 AND digest NOT GLOB '*[^0-9a-f]*'),
    content_language TEXT NOT NULL CHECK (content_language IN ('zh-CN','en')),
    spec TEXT NOT NULL CHECK (json_valid(spec)),
    preview TEXT NOT NULL CHECK (json_valid(preview)),
    published_ms INTEGER NOT NULL CHECK (published_ms>=0),
    UNIQUE (world_key,version_no)
) STRICT;

CREATE TABLE world_shelf (
    principal_id TEXT NOT NULL REFERENCES principal(id),
    world_id TEXT NOT NULL REFERENCES world_version(id),
    archived INTEGER NOT NULL CHECK (archived IN (0,1)),
    PRIMARY KEY (principal_id,world_id)
) STRICT;

-- 02 世界兑换码
CREATE TABLE world_code (
    id TEXT NOT NULL PRIMARY KEY,
    world_id TEXT NOT NULL REFERENCES world_version(id),
    code_hash TEXT NOT NULL CHECK (length(code_hash)=64 AND code_hash NOT GLOB '*[^0-9a-f]*'),
    scope TEXT NOT NULL CHECK (scope IN ('PUBLIC','GRANTED')),
    expires_ms INTEGER NULL CHECK (expires_ms>=0),
    revoked_ms INTEGER NULL CHECK (revoked_ms>=0),
    UNIQUE (code_hash)
) STRICT;

-- 03 剧本定义
CREATE TABLE script_version (
    id TEXT NOT NULL PRIMARY KEY,
    tests TEXT NOT NULL CHECK (json_valid(tests)),
    world_id TEXT NOT NULL REFERENCES world_version(id),
    owner_id TEXT NOT NULL REFERENCES principal(id),
    version_no INTEGER NOT NULL CHECK (version_no>=0),
    digest TEXT NOT NULL CHECK (length(digest)=64 AND digest NOT GLOB '*[^0-9a-f]*'),
    preview TEXT NOT NULL CHECK (json_valid(preview)),
    opening TEXT NOT NULL CHECK (json_valid(opening)),
    UNIQUE (world_id,owner_id,digest)
) STRICT;

-- 03 声明式分支
CREATE TABLE script_rule (
    id TEXT NOT NULL PRIMARY KEY,
    script_id TEXT NOT NULL REFERENCES script_version(id),
    rule_key TEXT NOT NULL,
    kind TEXT NOT NULL CHECK (kind IN ('BRANCH','ENDING')),
    priority INTEGER NOT NULL CHECK (priority>=0),
    predicate TEXT NOT NULL CHECK (json_valid(predicate)),
    effect TEXT NOT NULL CHECK (json_valid(effect)),
    UNIQUE (script_id,rule_key),
    UNIQUE (script_id,kind,priority)
) STRICT;

-- 03 已命中分支
CREATE TABLE script_mark (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    rule_id TEXT NOT NULL REFERENCES script_rule(id),
    seq INTEGER NOT NULL CHECK (seq>=0),
    UNIQUE (room_id,rule_id)
) STRICT;

-- 04 房间聚合
CREATE TABLE room (
    id TEXT NOT NULL PRIMARY KEY,
    owner_id TEXT NULL REFERENCES principal(id),
    world_id TEXT NOT NULL REFERENCES world_version(id),
    script_id TEXT NULL REFERENCES script_version(id),
    mode TEXT NOT NULL CHECK (mode IN ('SOLO','MULTI')),
    style TEXT NOT NULL CHECK (style IN ('COOP','SCRIPT')),
    setup_mode TEXT NOT NULL DEFAULT 'STANDARD' CHECK (setup_mode IN ('STANDARD','RANDOM_AUTO') AND (setup_mode='STANDARD' OR style='COOP')),
    story_language TEXT NOT NULL CHECK (story_language IN ('zh-CN','en')),
    capacity INTEGER NOT NULL CHECK (capacity>=0),
    min_start INTEGER NOT NULL CHECK (min_start>=0),
    policy TEXT NOT NULL CHECK (json_valid(policy)),
    next_limit_ms INTEGER NULL CHECK (next_limit_ms>=0),
    inference_scope TEXT NOT NULL CHECK (json_valid(inference_scope)),
    pending_inference TEXT NULL CHECK (pending_inference IS NULL OR json_valid(pending_inference)),
    ending_candidate TEXT NULL CHECK (ending_candidate IS NULL OR json_valid(ending_candidate)),
    lifecycle TEXT NOT NULL CHECK (lifecycle IN ('LOBBY','RUNNING','SEALED','COMPLETED','ARCHIVED')),
    phase TEXT NOT NULL CHECK (phase IN ('LOBBY','OPENING','COLLECTING','LOCKED','RESOLVING','RENDERING','AUTO','NO_ACTION','EPILOGUE','DONE')),
    pause TEXT NULL CHECK (pause IN ('MANUAL','EMPTY','RESTART')),
    archived_from TEXT NULL,
    epoch INTEGER NOT NULL CHECK (epoch>=0),
    revision INTEGER NOT NULL CHECK (revision>=0),
    head_seq INTEGER NOT NULL CHECK (head_seq>=0),
    visible_seq INTEGER NOT NULL CHECK (visible_seq>=0),
    story_tick INTEGER NOT NULL,
    rule_version TEXT NOT NULL,
    CHECK (capacity BETWEEN 1 AND 4 AND min_start BETWEEN 1 AND capacity),
    CHECK ((mode='SOLO' AND capacity=1) OR (mode='MULTI' AND min_start>=2)),
    CHECK ((style='SCRIPT')=(script_id IS NOT NULL)),
    CHECK (visible_seq<=head_seq),
    CHECK (next_limit_ms IS NULL OR next_limit_ms>0)
) STRICT;

-- 04 房间身份
CREATE TABLE member (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    principal_id TEXT NOT NULL REFERENCES principal(id),
    joined_ms INTEGER NOT NULL CHECK (joined_ms>=0),
    consent TEXT NOT NULL CHECK (json_valid(consent)),
    successor INTEGER NOT NULL CHECK (successor IN (0,1)),
    read_until INTEGER NULL CHECK (read_until>=0),
    UNIQUE (room_id,principal_id)
) STRICT;

-- 04 席位
CREATE TABLE seat (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    number INTEGER NOT NULL CHECK (number>=0),
    auto_template_key TEXT NULL,
    member_id TEXT NULL REFERENCES member(id),
    state TEXT NOT NULL CHECK (state IN ('FREE','RESERVED','BOUND','ACTIVE','RETIRED')),
    ready INTEGER NOT NULL CHECK (ready IN (0,1)),
    entered_round INTEGER NULL CHECK (entered_round>=0),
    retired_seq INTEGER NULL CHECK (retired_seq>=0),
    UNIQUE (room_id,number),
    UNIQUE (room_id,auto_template_key),
    UNIQUE (member_id),
    CHECK ((state='FREE')=(member_id IS NULL))
) STRICT;

-- 04 随机开局
CREATE TABLE random_launch (
    id TEXT NOT NULL PRIMARY KEY,
    principal_id TEXT NOT NULL REFERENCES principal(id),
    settings TEXT NOT NULL CHECK (json_valid(settings)),
    variation TEXT NOT NULL CHECK (length(variation)=64 AND variation NOT GLOB '*[^0-9a-f]*'),
    revision INTEGER NOT NULL CHECK (revision>=1),
    job_id TEXT NOT NULL UNIQUE REFERENCES model_job(id),
    room_id TEXT NULL UNIQUE REFERENCES room(id),
    created_ms INTEGER NOT NULL CHECK (created_ms>=0)
) STRICT;
CREATE INDEX random_launch_by_owner ON random_launch(principal_id,created_ms,id);

-- 05 建角及暂占
CREATE TABLE role_draft (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    seat_id TEXT NOT NULL REFERENCES seat(id),
    source TEXT NOT NULL CHECK (source IN ('TEMPLATE','CUSTOM','RANDOM')),
    template_key TEXT NULL,
    card TEXT NOT NULL CHECK (json_valid(card)),
    revision INTEGER NOT NULL CHECK (revision>=0),
    review TEXT NOT NULL CHECK (review IN ('DRAFT','PENDING','PASS','REWRITE','MISSING','INVALID')),
    reason TEXT NULL,
    reserved_until INTEGER NULL CHECK (reserved_until>=0)
) STRICT;

-- 05 角色实例
CREATE TABLE actor (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    seat_id TEXT NULL REFERENCES seat(id),
    template_key TEXT NULL,
    card TEXT NOT NULL CHECK (json_valid(card)),
    location TEXT NOT NULL,
    controller TEXT NOT NULL CHECK (controller IN ('HUMAN','PROXY','NPC')),
    control_rev INTEGER NOT NULL CHECK (control_rev>=0),
    life TEXT NOT NULL CHECK (life IN ('ALIVE','REVIVABLE','FINAL_DEAD')),
    ability TEXT NOT NULL CHECK (ability IN ('ABLE','INCAPACITATED')),
    birth_tick INTEGER NULL,
    age_anchor TEXT NOT NULL CHECK (json_valid(age_anchor)),
    lifespan_tick INTEGER NULL,
    entered_tick INTEGER NOT NULL,
    UNIQUE (seat_id),
    UNIQUE (room_id,template_key)
) STRICT;

-- 05 控制变更
CREATE TABLE control_log (
    id TEXT NOT NULL PRIMARY KEY,
    actor_id TEXT NOT NULL REFERENCES actor(id),
    from_mode TEXT NOT NULL,
    to_mode TEXT NOT NULL,
    revision INTEGER NOT NULL CHECK (revision>=0),
    cause TEXT NOT NULL CHECK (cause IN ('ENABLE','RECLAIM','EXIT','REMOVE')),
    effective_round INTEGER NOT NULL CHECK (effective_round>=0),
    state TEXT NOT NULL CHECK (state IN ('PENDING','APPLIED')),
    issuer_id TEXT NOT NULL REFERENCES principal(id),
    UNIQUE (actor_id,revision)
) STRICT;

-- 06 轮次
CREATE TABLE game_round (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    number INTEGER NOT NULL CHECK (number>=0),
    kind TEXT NOT NULL CHECK (kind IN ('OPENING','PLAYER','AUTO')),
    state TEXT NOT NULL CHECK (state IN ('COLLECTING','LOCKED','RESOLVING','COMMITTED','PUBLISHED')),
    base_seq INTEGER NOT NULL CHECK (base_seq>=0),
    limit_ms INTEGER NULL CHECK (limit_ms>=0),
    grace_ms INTEGER NOT NULL CHECK (grace_ms>=0),
    lock_hash TEXT NULL CHECK (length(lock_hash)=64 AND lock_hash NOT GLOB '*[^0-9a-f]*'),
    lock_list TEXT NULL CHECK (lock_list IS NULL OR json_valid(lock_list)),
    commit_seq INTEGER NULL CHECK (commit_seq>=0),
    submit_closed_ms INTEGER NULL CHECK (submit_closed_ms>=0),
    next_points TEXT NULL CHECK (next_points IS NULL OR json_valid(next_points)),
    model_profile_id TEXT NULL REFERENCES model_profile(id),
    UNIQUE (room_id,number),
    CHECK (grace_ms>0)
) STRICT;

-- 06 个人行动窗口
CREATE TABLE action_point (
    id TEXT NOT NULL PRIMARY KEY,
    round_id TEXT NOT NULL REFERENCES game_round(id),
    actor_id TEXT NOT NULL REFERENCES actor(id),
    base_seq INTEGER NOT NULL CHECK (base_seq>=0),
    prompt TEXT NOT NULL,
    relevant TEXT NOT NULL CHECK (json_valid(relevant)),
    status TEXT NOT NULL CHECK (status IN ('OPEN','CHECKING','READY','REWRITE','TIMEOUT','EXEMPT')),
    revision INTEGER NOT NULL CHECK (revision>=0),
    chosen_id TEXT NULL REFERENCES action_input(id),
    remaining_ms INTEGER NULL CHECK (remaining_ms>=0),
    grace_left_ms INTEGER NULL CHECK (grace_left_ms>=0),
    timer_epoch INTEGER NOT NULL CHECK (timer_epoch>=0),
    clock_state TEXT NOT NULL CHECK (clock_state IN ('RUNNING','FROZEN','UNLIMITED','CLOSED')),
    checkpoint_ms INTEGER NOT NULL CHECK (checkpoint_ms>=0),
    UNIQUE (round_id,actor_id)
) STRICT;

-- 06 在途提交
CREATE TABLE submission (
    id TEXT NOT NULL PRIMARY KEY,
    point_id TEXT NOT NULL REFERENCES action_point(id),
    revision INTEGER NOT NULL CHECK (revision>=0),
    body_hash TEXT NOT NULL CHECK (length(body_hash)=64 AND body_hash NOT GLOB '*[^0-9a-f]*'),
    ticket_hash TEXT NOT NULL CHECK (length(ticket_hash)=64 AND ticket_hash NOT GLOB '*[^0-9a-f]*'),
    timer_epoch INTEGER NOT NULL CHECK (timer_epoch>=0),
    control_rev INTEGER NOT NULL CHECK (control_rev>=0),
    sent_offset_ms INTEGER NOT NULL CHECK (sent_offset_ms>=0),
    received_ms INTEGER NOT NULL CHECK (received_ms>=0),
    state TEXT NOT NULL CHECK (state IN ('RESERVED','RECEIVED','EXPIRED')),
    UNIQUE (point_id,revision)
) STRICT;

-- 06 输入及检查版本
CREATE TABLE action_input (
    id TEXT NOT NULL PRIMARY KEY,
    point_id TEXT NOT NULL REFERENCES action_point(id),
    revision INTEGER NOT NULL CHECK (revision>=0),
    control_rev INTEGER NOT NULL CHECK (control_rev>=0),
    source TEXT NOT NULL CHECK (source IN ('HUMAN','WAIT','PROXY','HESITATION')),
    hesitation_cause TEXT NULL CHECK (hesitation_cause IN ('VOLUNTARY','TIMEOUT','HOST_CLOSE','REVIEW_FAILED')),
    raw TEXT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('PENDING','PASS','REWRITE','SUPERSEDED','ERROR')),
    reason TEXT NULL,
    intent TEXT NULL CHECK (intent IS NULL OR json_valid(intent)),
    job_id TEXT NULL REFERENCES model_job(id),
    UNIQUE (point_id,revision),
    CHECK ((source='HESITATION')=(hesitation_cause IS NOT NULL)),
    CHECK (source!='HESITATION' OR (status IN ('PASS','SUPERSEDED') AND job_id IS NULL AND intent IS NULL AND length(trim(raw))>0))
) STRICT;

-- 07 模型配置
CREATE TABLE model_profile (
    id TEXT NOT NULL PRIMARY KEY,
    provider TEXT NOT NULL CHECK (provider IN ('OPENAI','DEEPSEEK','CUSTOM','FIXTURE')),
    probe_state TEXT NOT NULL CHECK (probe_state IN ('PROBING','READY','FAILED')),
    active INTEGER NOT NULL CHECK (active IN (0,1) AND (active=0 OR probe_state='READY')),
    adapter TEXT NOT NULL CHECK (adapter IN ('RESPONSES','CHAT','FIXTURE')),
    endpoint TEXT NOT NULL,
    model TEXT NOT NULL,
    secret_ref TEXT NULL,
    capabilities TEXT NOT NULL CHECK (json_valid(capabilities)),
    max_parallel INTEGER NOT NULL CHECK (max_parallel>=0),
    local_only INTEGER NOT NULL CHECK (local_only IN (0,1)),
    CHECK (max_parallel>0)
) STRICT;

-- 07 持久模型工作
CREATE TABLE model_job (
    id TEXT NOT NULL PRIMARY KEY,
    requester_id TEXT NULL REFERENCES principal(id),
    room_id TEXT NULL REFERENCES room(id),
    logical_key TEXT NOT NULL,
    purpose TEXT NOT NULL,
    subject TEXT NOT NULL,
    boundary INTEGER NOT NULL CHECK (boundary>=0),
    epoch INTEGER NOT NULL CHECK (epoch>=0),
    attempt INTEGER NOT NULL CHECK (attempt>=0),
    profile_id TEXT NOT NULL REFERENCES model_profile(id),
    prompt_ver TEXT NOT NULL,
    output_language TEXT NOT NULL,
    prompt_locale TEXT NOT NULL,
    prefix_hash TEXT NOT NULL CHECK (length(prefix_hash)=64 AND prefix_hash NOT GLOB '*[^0-9a-f]*'),
    schema_ver TEXT NOT NULL,
    input_hash TEXT NOT NULL CHECK (length(input_hash)=64 AND input_hash NOT GLOB '*[^0-9a-f]*'),
    input_json TEXT NOT NULL CHECK (json_valid(input_json)),
    output_json TEXT NULL CHECK (output_json IS NULL OR json_valid(output_json)),
    state TEXT NOT NULL CHECK (state IN ('QUEUED','LEASED','DONE','RETRY','BLOCKED','STALE')),
    lease_until INTEGER NULL CHECK (lease_until>=0),
    retry_ms INTEGER NULL CHECK (retry_ms>=0),
    error TEXT NULL,
    usage TEXT NULL CHECK (usage IS NULL OR json_valid(usage)),
    UNIQUE (logical_key)
) STRICT;

CREATE UNIQUE INDEX one_active_model ON model_profile(active) WHERE active=1;

CREATE TABLE model_usage_call (
    job_id TEXT NOT NULL REFERENCES model_job(id),
    attempt INTEGER NOT NULL CHECK (attempt>0),
    call_no INTEGER NOT NULL CHECK (call_no>0),
    sent_ms INTEGER NOT NULL CHECK (sent_ms>=0),
    state TEXT NOT NULL CHECK (state IN ('PENDING','SUCCEEDED','FAILED','UNKNOWN')),
    usage_source TEXT NOT NULL CHECK (usage_source IN ('REPORTED','UNAVAILABLE')),
    tokens TEXT NULL CHECK (tokens IS NULL OR json_valid(tokens)),
    CHECK ((usage_source='REPORTED')=(tokens IS NOT NULL)),
    PRIMARY KEY (job_id,attempt,call_no)
) STRICT;
CREATE INDEX model_usage_by_time ON model_usage_call(sent_ms);

-- 07 视角记忆
CREATE TABLE memory_digest (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    subject TEXT NOT NULL,
    purpose TEXT NOT NULL,
    until_seq INTEGER NOT NULL CHECK (until_seq>=0),
    policy_ver INTEGER NOT NULL CHECK (policy_ver>=0),
    input_hash TEXT NOT NULL CHECK (length(input_hash)=64 AND input_hash NOT GLOB '*[^0-9a-f]*'),
    evidence TEXT NOT NULL CHECK (json_valid(evidence)),
    body TEXT NOT NULL,
    UNIQUE (room_id,subject,purpose,until_seq,input_hash,policy_ver)
) STRICT;

-- 08 锁定的主持计划
CREATE TABLE resolution_plan (
    id TEXT NOT NULL PRIMARY KEY,
    round_id TEXT NOT NULL REFERENCES game_round(id),
    lock_hash TEXT NOT NULL CHECK (length(lock_hash)=64 AND lock_hash NOT GLOB '*[^0-9a-f]*'),
    plan TEXT NOT NULL CHECK (json_valid(plan)),
    digest TEXT NOT NULL CHECK (length(digest)=64 AND digest NOT GLOB '*[^0-9a-f]*'),
    UNIQUE (round_id)
) STRICT;

-- 08 固定抽样
CREATE TABLE random_check (
    id TEXT NOT NULL PRIMARY KEY,
    plan_id TEXT NOT NULL REFERENCES resolution_plan(id),
    conflict_key TEXT NOT NULL,
    mapping TEXT NOT NULL CHECK (json_valid(mapping)),
    upper_bound INTEGER NOT NULL CHECK (upper_bound>=0),
    value INTEGER NULL CHECK (value>=0),
    outcome TEXT NULL,
    UNIQUE (plan_id,conflict_key),
    CHECK (upper_bound BETWEEN 1 AND 2147483647),
    CHECK (value IS NULL OR value<upper_bound),
    CHECK ((value IS NULL)=(outcome IS NULL))
) STRICT;

-- 08 正式事实日志
CREATE TABLE story_event (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    round_id TEXT NOT NULL REFERENCES game_round(id),
    seq INTEGER NOT NULL CHECK (seq>=0),
    beat INTEGER NOT NULL CHECK (beat>=0),
    tick INTEGER NOT NULL,
    kind TEXT NOT NULL,
    payload TEXT NOT NULL CHECK (json_valid(payload)),
    causes TEXT NOT NULL CHECK (json_valid(causes)),
    random_id TEXT NULL REFERENCES random_check(id),
    UNIQUE (room_id,seq)
) STRICT;

-- 08 物品状态
CREATE TABLE item (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    item_key TEXT NOT NULL,
    label TEXT NOT NULL,
    owner_actor TEXT NULL REFERENCES actor(id),
    location TEXT NULL,
    quantity INTEGER NOT NULL CHECK (quantity>=0),
    seq INTEGER NOT NULL CHECK (seq>=0),
    UNIQUE (room_id,item_key),
    CHECK ((owner_actor IS NULL)!=(location IS NULL))
) STRICT;

-- 08 事实及传闻
CREATE TABLE fact (
    id TEXT NOT NULL PRIMARY KEY,
    fact_key TEXT NOT NULL,
    room_id TEXT NOT NULL REFERENCES room(id),
    subject TEXT NOT NULL,
    predicate TEXT NOT NULL,
    value TEXT NOT NULL CHECK (json_valid(value)),
    basis TEXT NOT NULL CHECK (basis IN ('OBSERVED','CLAIM','RULE')),
    start_seq INTEGER NOT NULL CHECK (start_seq>=0),
    end_seq INTEGER NULL CHECK (end_seq>=0),
    event_id TEXT NOT NULL REFERENCES story_event(id),
    UNIQUE (room_id,fact_key,start_seq),
    CHECK (end_seq IS NULL OR end_seq>=start_seq)
) STRICT;

-- 09 剧情阻塞项
CREATE TABLE milestone (
    id TEXT NOT NULL PRIMARY KEY,
    node_key TEXT NOT NULL,
    room_id TEXT NOT NULL REFERENCES room(id),
    kind TEXT NOT NULL CHECK (kind IN ('CHOICE','WAKE','REVIVE','CANON','GOAL','PROMISE','LIFESPAN')),
    subject TEXT NOT NULL,
    due_tick INTEGER NULL,
    state TEXT NOT NULL CHECK (state IN ('OPEN','DONE','DIVERGED')),
    evidence TEXT NOT NULL CHECK (json_valid(evidence)),
    UNIQUE (room_id,node_key)
) STRICT;

CREATE TABLE ending_request (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    issuer_id TEXT NOT NULL REFERENCES principal(id),
    seq INTEGER NOT NULL CHECK (seq>=0),
    rule_id TEXT NULL REFERENCES script_rule(id),
    eligible TEXT NOT NULL CHECK (json_valid(eligible) AND json_type(eligible)='array' AND json_array_length(eligible)>0),
    votes TEXT NOT NULL CHECK (json_valid(votes) AND json_type(votes)='array'),
    state TEXT NOT NULL CHECK (state IN ('OPEN','REJECTED','CANCELLED','APPROVED')),
    created_ms INTEGER NOT NULL CHECK (created_ms>=0)
) STRICT;
CREATE UNIQUE INDEX ending_one_open ON ending_request(room_id) WHERE state='OPEN';

-- 09 唯一封存
CREATE TABLE ending (
    id TEXT NOT NULL PRIMARY KEY,
    request_id TEXT NOT NULL UNIQUE REFERENCES ending_request(id),
    room_id TEXT NOT NULL REFERENCES room(id),
    seq INTEGER NOT NULL CHECK (seq>=0),
    tick INTEGER NOT NULL,
    rule_id TEXT NULL REFERENCES script_rule(id),
    evidence TEXT NOT NULL CHECK (json_valid(evidence)),
    snapshot_hash TEXT NOT NULL CHECK (length(snapshot_hash)=64 AND snapshot_hash NOT GLOB '*[^0-9a-f]*'),
    status TEXT NOT NULL CHECK (status IN ('PENDING','PUBLISHED')),
    UNIQUE (room_id)
) STRICT;

-- 10 知情授予
CREATE TABLE knowledge (
    id TEXT NOT NULL PRIMARY KEY,
    actor_id TEXT NOT NULL REFERENCES actor(id),
    fact_id TEXT NOT NULL REFERENCES fact(id),
    acquired_seq INTEGER NOT NULL CHECK (acquired_seq>=0),
    mode TEXT NOT NULL CHECK (mode IN ('OPENING','WITNESS','SHARE','PUBLIC')),
    UNIQUE (actor_id,fact_id)
) STRICT;

-- 10 故事发布物
CREATE TABLE publication (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    round_id TEXT NOT NULL REFERENCES game_round(id),
    from_seq INTEGER NOT NULL CHECK (from_seq>=0),
    to_seq INTEGER NOT NULL CHECK (to_seq>=0),
    kind TEXT NOT NULL CHECK (kind IN ('SCENE','PRIVATE','BROADCAST','EPILOGUE','RECAP')),
    source_key TEXT NOT NULL,
    scope_hash TEXT NOT NULL CHECK (length(scope_hash)=64 AND scope_hash NOT GLOB '*[^0-9a-f]*'),
    body TEXT NOT NULL,
    evidence TEXT NOT NULL CHECK (json_valid(evidence)),
    state TEXT NOT NULL CHECK (state IN ('STAGED','PUBLISHED')),
    UNIQUE (room_id,source_key),
    CHECK (from_seq<=to_seq)
) STRICT;

-- 10 历史阅读权
CREATE TABLE reader_grant (
    id TEXT NOT NULL PRIMARY KEY,
    pub_id TEXT NOT NULL REFERENCES publication(id),
    principal_id TEXT NOT NULL REFERENCES principal(id),
    prev_id TEXT NULL REFERENCES publication(id),
    UNIQUE (pub_id,principal_id)
) STRICT;

-- 10 私有增量
CREATE TABLE delivery (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    principal_id TEXT NOT NULL REFERENCES principal(id),
    cursor INTEGER NOT NULL CHECK (cursor>=0),
    kind TEXT NOT NULL,
    payload TEXT NOT NULL CHECK (json_valid(payload)),
    dedup_key TEXT NOT NULL,
    UNIQUE (room_id,principal_id,cursor),
    UNIQUE (room_id,principal_id,dedup_key)
) STRICT;

-- 11 公共交流
CREATE TABLE chat (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    author_id TEXT NOT NULL REFERENCES principal(id),
    body TEXT NOT NULL,
    created_ms INTEGER NOT NULL CHECK (created_ms>=0)
) STRICT;

-- 11 协作请求
CREATE TABLE offer (
    id TEXT NOT NULL PRIMARY KEY,
    round_id TEXT NOT NULL REFERENCES game_round(id),
    sender_id TEXT NOT NULL REFERENCES actor(id),
    receiver_id TEXT NOT NULL REFERENCES actor(id),
    sender_rev INTEGER NOT NULL CHECK (sender_rev>=0),
    receiver_rev INTEGER NOT NULL CHECK (receiver_rev>=0),
    body TEXT NOT NULL,
    expires_ms INTEGER NOT NULL CHECK (expires_ms>=0),
    state TEXT NOT NULL CHECK (state IN ('OPEN','ACCEPTED','DECLINED','EXPIRED'))
) STRICT;

-- 13 授权导出
CREATE TABLE export_job (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NULL REFERENCES room(id),
    world_id TEXT NULL REFERENCES world_version(id),
    issuer_id TEXT NOT NULL REFERENCES principal(id),
    scope TEXT NOT NULL CHECK (scope IN ('PERSONAL','PUBLIC','WORLD','BACKUP','DIAGNOSTIC')),
    format TEXT NOT NULL CHECK (format IN ('MD','TXT','HTML','PDF','DOCX','JSONL','ZIP','CSV')),
    boundary INTEGER NOT NULL CHECK (boundary>=0),
    policy_hash TEXT NOT NULL CHECK (length(policy_hash)=64 AND policy_hash NOT GLOB '*[^0-9a-f]*'),
    manifest TEXT NULL CHECK (manifest IS NULL OR json_valid(manifest)),
    output_hash TEXT NULL CHECK (length(output_hash)=64 AND output_hash NOT GLOB '*[^0-9a-f]*'),
    state TEXT NOT NULL CHECK (state IN ('PREVIEW','BUILDING','READY','FAILED'))
) STRICT;

-- 14 幂等结果
CREATE TABLE command_receipt (
    id TEXT NOT NULL PRIMARY KEY,
    principal_key TEXT NOT NULL,
    command_id TEXT NOT NULL,
    request_hash TEXT NOT NULL CHECK (length(request_hash)=64 AND request_hash NOT GLOB '*[^0-9a-f]*'),
    result TEXT NOT NULL CHECK (json_valid(result)),
    created_ms INTEGER NOT NULL CHECK (created_ms>=0),
    UNIQUE (principal_key,command_id)
) STRICT;

-- 14 一致状态检查点
CREATE TABLE checkpoint (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    seq INTEGER NOT NULL CHECK (seq>=0),
    rule_ver TEXT NOT NULL,
    state TEXT NOT NULL CHECK (json_valid(state)),
    digest TEXT NOT NULL CHECK (length(digest)=64 AND digest NOT GLOB '*[^0-9a-f]*'),
    UNIQUE (room_id,seq)
) STRICT;

-- 14 叙事反馈
CREATE TABLE issue (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    author_id TEXT NOT NULL REFERENCES principal(id),
    round_id TEXT NOT NULL REFERENCES game_round(id),
    event_ids TEXT NOT NULL CHECK (json_valid(event_ids)),
    kind TEXT NOT NULL CHECK (kind IN ('FACT','DEATH','RANDOM','STORY','OTHER')),
    detail TEXT NOT NULL,
    created_ms INTEGER NOT NULL CHECK (created_ms>=0)
) STRICT;

-- 14 本地运行测量
CREATE TABLE metric (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NULL REFERENCES room(id),
    category TEXT NOT NULL,
    dimensions TEXT NOT NULL CHECK (json_valid(dimensions)),
    value INTEGER NOT NULL CHECK (value>=0),
    unit TEXT NOT NULL CHECK (unit IN ('COUNT','MS','TOKENS','BYTES')),
    created_ms INTEGER NOT NULL CHECK (created_ms>=0)
) STRICT;

-- 01 完整上传对象
CREATE TABLE stored_blob (
    id TEXT NOT NULL PRIMARY KEY,
    owner_id TEXT NOT NULL REFERENCES principal(id),
    digest TEXT NOT NULL CHECK (length(digest)=64 AND digest NOT GLOB '*[^0-9a-f]*'),
    bytes INTEGER NOT NULL CHECK (bytes>=0),
    media_type TEXT NOT NULL,
    created_ms INTEGER NOT NULL CHECK (created_ms>=0),
    UNIQUE (owner_id,digest)
) STRICT;

-- 04 管理交接提名
CREATE TABLE manager_offer (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    issuer_id TEXT NOT NULL REFERENCES principal(id),
    target_id TEXT NOT NULL REFERENCES principal(id),
    status TEXT NOT NULL CHECK (status IN ('PROPOSED','ACCEPTED','VOID'))
) STRICT;

-- 05 入场审批
CREATE TABLE entry_decision (
    id TEXT NOT NULL PRIMARY KEY,
    draft_id TEXT NOT NULL REFERENCES role_draft(id),
    revision INTEGER NOT NULL CHECK (revision>=0),
    allowed INTEGER NOT NULL CHECK (allowed IN (0,1)),
    manager_id TEXT NOT NULL REFERENCES principal(id),
    UNIQUE (draft_id,revision)
) STRICT;

-- 10 跨设备阅读位置
CREATE TABLE reading_mark (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    principal_id TEXT NOT NULL REFERENCES principal(id),
    pub_id TEXT NOT NULL REFERENCES publication(id),
    offset_px INTEGER NOT NULL CHECK (offset_px>=0),
    updated_ms INTEGER NOT NULL CHECK (updated_ms>=0),
    UNIQUE (room_id,principal_id)
) STRICT;

-- 10 分队和场景历史
CREATE TABLE team_presence (
    id TEXT NOT NULL PRIMARY KEY,
    actor_id TEXT NOT NULL REFERENCES actor(id),
    scene_key TEXT NOT NULL,
    team_key TEXT NULL,
    start_seq INTEGER NOT NULL CHECK (start_seq>=0),
    end_seq INTEGER NULL CHECK (end_seq>=0)
) STRICT;

-- 14 持久领域任务
CREATE TABLE task_outbox (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    kind TEXT NOT NULL,
    semantic_key TEXT NOT NULL,
    epoch INTEGER NOT NULL CHECK (epoch>=0),
    body TEXT NOT NULL CHECK (json_valid(body)),
    state TEXT NOT NULL CHECK (state IN ('QUEUED','LEASED','DONE','STALE')),
    attempt INTEGER NOT NULL CHECK (attempt>=0),
    lease_until INTEGER NULL CHECK (lease_until>=0),
    UNIQUE (semantic_key)
) STRICT;

-- 10 已发布个人快照
CREATE TABLE published_view (
    id TEXT NOT NULL PRIMARY KEY,
    room_id TEXT NOT NULL REFERENCES room(id),
    principal_id TEXT NOT NULL REFERENCES principal(id),
    seq INTEGER NOT NULL CHECK (seq>=0),
    view TEXT NOT NULL CHECK (json_valid(view)),
    cursor INTEGER NOT NULL CHECK (cursor>=0),
    UNIQUE (room_id,principal_id)
) STRICT;

CREATE UNIQUE INDEX one_open_round ON game_round(room_id) WHERE state IN ('COLLECTING','LOCKED','RESOLVING','COMMITTED');
CREATE UNIQUE INDEX one_active_slot_claim ON role_draft(seat_id) WHERE reserved_until IS NOT NULL;
CREATE UNIQUE INDEX one_scene_position ON team_presence(actor_id) WHERE end_seq IS NULL;
CREATE UNIQUE INDEX one_current_fact ON fact(room_id,subject,predicate) WHERE end_seq IS NULL;
CREATE INDEX timeline_next ON milestone(room_id,state,due_tick);
CREATE INDEX jobs_ready ON model_job(state,retry_ms,lease_until);
CREATE INDEX outbox_ready ON task_outbox(state,lease_until);
CREATE INDEX event_round ON story_event(round_id,seq);
CREATE INDEX grants_for_reader ON reader_grant(principal_id,pub_id);
CREATE INDEX fact_history ON fact(room_id,subject,predicate,start_seq,end_seq);
CREATE TRIGGER random_launch_pending_insert BEFORE INSERT ON random_launch
WHEN NEW.room_id IS NOT NULL OR NOT EXISTS (
    SELECT 1 FROM model_job WHERE id=NEW.job_id AND purpose='RANDOM_SETUP'
      AND room_id IS NULL AND requester_id=NEW.principal_id
)
BEGIN SELECT RAISE(ABORT,'INVALID_RANDOM_SETUP_JOB'); END;
CREATE TRIGGER random_launch_job_guard BEFORE UPDATE OF job_id,revision ON random_launch
WHEN NEW.job_id IS OLD.job_id OR NEW.revision!=OLD.revision+1 OR NOT EXISTS (
    SELECT 1 FROM model_job WHERE id=NEW.job_id AND purpose='RANDOM_SETUP'
      AND room_id IS NULL AND requester_id=NEW.principal_id
)
BEGIN SELECT RAISE(ABORT,'INVALID_RANDOM_SETUP_JOB'); END;
CREATE TRIGGER random_launch_frozen BEFORE UPDATE ON random_launch
WHEN OLD.room_id IS NOT NULL OR NEW.principal_id IS NOT OLD.principal_id
  OR NEW.settings IS NOT OLD.settings OR NEW.variation IS NOT OLD.variation OR NEW.created_ms!=OLD.created_ms
BEGIN SELECT RAISE(ABORT,'RANDOM_LAUNCH_FIXED'); END;
CREATE TRIGGER random_launch_room_guard BEFORE UPDATE OF room_id ON random_launch
WHEN NEW.room_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM room JOIN model_job ON model_job.id=NEW.job_id
    WHERE room.id=NEW.room_id AND room.setup_mode='RANDOM_AUTO' AND room.owner_id=NEW.principal_id
      AND room.mode=json_extract(NEW.settings,'$.mode')
      AND room.capacity=json_extract(NEW.settings,'$.capacity')
      AND room.min_start=json_extract(NEW.settings,'$.minStart')
      AND room.story_language=json_extract(NEW.settings,'$.storyLanguage')
      AND model_job.state='DONE'
)
BEGIN SELECT RAISE(ABORT,'INVALID_RANDOM_ROOM'); END;
CREATE TRIGGER seat_auto_template_guard BEFORE INSERT ON seat
WHEN (NEW.auto_template_key IS NOT NULL) != (
    SELECT setup_mode='RANDOM_AUTO' FROM room WHERE id=NEW.room_id
)
BEGIN SELECT RAISE(ABORT,'INVALID_AUTO_TEMPLATE'); END;
CREATE TRIGGER seat_auto_template_frozen BEFORE UPDATE OF auto_template_key ON seat
WHEN OLD.auto_template_key IS NOT NEW.auto_template_key
BEGIN SELECT RAISE(ABORT,'AUTO_TEMPLATE_FIXED'); END;
CREATE TRIGGER retired_permanent BEFORE UPDATE ON seat WHEN OLD.state='RETIRED' AND (NEW.state!='RETIRED' OR NEW.member_id IS NOT OLD.member_id) BEGIN SELECT RAISE(ABORT,'SEAT_RETIRED'); END;
CREATE TRIGGER sealed_roll BEFORE UPDATE ON random_check WHEN OLD.value IS NOT NULL OR NEW.mapping!=OLD.mapping OR NEW.upper_bound!=OLD.upper_bound OR NEW.conflict_key!=OLD.conflict_key OR NEW.plan_id!=OLD.plan_id BEGIN SELECT RAISE(ABORT,'ROLL_FROZEN'); END;
CREATE TRIGGER room_fixed BEFORE UPDATE ON room WHEN OLD.mode!=NEW.mode OR OLD.style!=NEW.style OR OLD.setup_mode!=NEW.setup_mode OR OLD.story_language!=NEW.story_language OR OLD.world_id!=NEW.world_id OR OLD.script_id IS NOT NEW.script_id OR OLD.capacity!=NEW.capacity BEGIN SELECT RAISE(ABORT,'ROOM_FIXED'); END;
CREATE UNIQUE INDEX one_reserved_template ON role_draft(room_id,template_key) WHERE reserved_until IS NOT NULL;
CREATE INDEX ready_delivery ON delivery(principal_id,room_id,cursor);
CREATE INDEX recent_actor_facts ON knowledge(actor_id,acquired_seq);
CREATE INDEX reading_period ON team_presence(actor_id,start_seq,end_seq);
CREATE TRIGGER immutable_world_version_update BEFORE UPDATE ON world_version BEGIN SELECT RAISE(ABORT,'IMMUTABLE'); END;
CREATE TRIGGER immutable_world_version_delete BEFORE DELETE ON world_version BEGIN SELECT RAISE(ABORT,'IMMUTABLE'); END;
CREATE TRIGGER immutable_script_version_update BEFORE UPDATE ON script_version BEGIN SELECT RAISE(ABORT,'IMMUTABLE'); END;
CREATE TRIGGER immutable_script_version_delete BEFORE DELETE ON script_version BEGIN SELECT RAISE(ABORT,'IMMUTABLE'); END;
CREATE TRIGGER immutable_script_rule_update BEFORE UPDATE ON script_rule BEGIN SELECT RAISE(ABORT,'IMMUTABLE'); END;
CREATE TRIGGER immutable_script_rule_delete BEFORE DELETE ON script_rule BEGIN SELECT RAISE(ABORT,'IMMUTABLE'); END;
CREATE TRIGGER immutable_resolution_plan_update BEFORE UPDATE ON resolution_plan BEGIN SELECT RAISE(ABORT,'IMMUTABLE'); END;
CREATE TRIGGER immutable_resolution_plan_delete BEFORE DELETE ON resolution_plan BEGIN SELECT RAISE(ABORT,'IMMUTABLE'); END;
CREATE TRIGGER immutable_story_event_update BEFORE UPDATE ON story_event BEGIN SELECT RAISE(ABORT,'IMMUTABLE'); END;
CREATE TRIGGER immutable_story_event_delete BEFORE DELETE ON story_event BEGIN SELECT RAISE(ABORT,'IMMUTABLE'); END;
CREATE TRIGGER guard_world_language BEFORE INSERT ON room
WHEN NOT EXISTS (SELECT 1 FROM world_version WHERE id=NEW.world_id AND content_language=NEW.story_language)
BEGIN SELECT RAISE(ABORT,'WORLD_LANGUAGE_MISMATCH'); END;
CREATE TRIGGER guard_ending_request_insert BEFORE INSERT ON ending_request
WHEN NOT EXISTS (SELECT 1 FROM room WHERE id=NEW.room_id AND owner_id=NEW.issuer_id AND head_seq=NEW.seq AND visible_seq=NEW.seq AND lifecycle='RUNNING' AND pause IS NULL AND phase IN ('COLLECTING','NO_ACTION'))
 OR (NEW.rule_id IS NOT NULL AND NOT EXISTS (
   SELECT 1 FROM room r JOIN script_rule s ON r.script_id=s.script_id WHERE r.id=NEW.room_id AND s.id=NEW.rule_id AND s.kind='ENDING'
 ))
BEGIN SELECT RAISE(ABORT,'INVALID_ENDING_REQUEST'); END;
CREATE TRIGGER guard_ending_insert BEFORE INSERT ON ending
WHEN NOT EXISTS (
    SELECT 1 FROM ending_request e JOIN room r ON r.id=e.room_id
    WHERE e.id=NEW.request_id AND e.room_id=NEW.room_id AND e.seq=NEW.seq AND e.rule_id IS NEW.rule_id
      AND e.state='APPROVED' AND r.head_seq=NEW.seq AND r.visible_seq=NEW.seq AND r.owner_id=e.issuer_id
      AND r.lifecycle='RUNNING' AND r.pause IS NULL AND r.phase IN ('COLLECTING','NO_ACTION')
      AND json_array_length(e.eligible)=json_array_length(e.votes)
      AND NOT EXISTS (SELECT value FROM json_each(e.eligible) EXCEPT SELECT value FROM json_each(e.votes))
)
BEGIN SELECT RAISE(ABORT,'ENDING_NOT_APPROVED'); END;
CREATE TRIGGER guard_room_insert BEFORE INSERT ON room
WHEN NEW.script_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM script_version WHERE id=NEW.script_id AND world_id=NEW.world_id)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TRIGGER guard_room_update BEFORE UPDATE ON room
WHEN NEW.script_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM script_version WHERE id=NEW.script_id AND world_id=NEW.world_id)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TRIGGER guard_seat_insert BEFORE INSERT ON seat
WHEN NEW.member_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM member WHERE id=NEW.member_id AND room_id=NEW.room_id)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TRIGGER guard_seat_update BEFORE UPDATE ON seat
WHEN NEW.member_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM member WHERE id=NEW.member_id AND room_id=NEW.room_id)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TRIGGER guard_initial_auto_actor BEFORE INSERT ON actor
WHEN NEW.seat_id IS NOT NULL AND EXISTS (
  SELECT 1 FROM room JOIN seat ON seat.room_id=room.id
  WHERE room.id=NEW.room_id AND seat.id=NEW.seat_id AND room.setup_mode='RANDOM_AUTO'
    AND room.lifecycle='LOBBY' AND (seat.member_id IS NULL OR NEW.template_key IS NOT seat.auto_template_key)
)
BEGIN SELECT RAISE(ABORT,'INVALID_INITIAL_AUTO_ACTOR'); END;
CREATE TRIGGER guard_actor_insert BEFORE INSERT ON actor
WHEN NEW.seat_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM seat WHERE id=NEW.seat_id AND room_id=NEW.room_id)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TRIGGER guard_actor_update BEFORE UPDATE ON actor
WHEN NEW.seat_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM seat WHERE id=NEW.seat_id AND room_id=NEW.room_id)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TRIGGER guard_role_draft_insert BEFORE INSERT ON role_draft
WHEN NOT EXISTS (SELECT 1 FROM seat WHERE id=NEW.seat_id AND room_id=NEW.room_id)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TRIGGER guard_role_draft_update BEFORE UPDATE ON role_draft
WHEN NOT EXISTS (SELECT 1 FROM seat WHERE id=NEW.seat_id AND room_id=NEW.room_id)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TRIGGER guard_action_point_insert BEFORE INSERT ON action_point
WHEN NOT EXISTS (SELECT 1 FROM game_round r JOIN actor a ON a.room_id=r.room_id WHERE r.id=NEW.round_id AND a.id=NEW.actor_id) OR (NEW.chosen_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM action_input WHERE id=NEW.chosen_id AND point_id=NEW.id AND revision=NEW.revision AND status='PASS')) OR (NEW.status='READY' AND NEW.chosen_id IS NULL)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TRIGGER guard_action_point_update BEFORE UPDATE ON action_point
WHEN NOT EXISTS (SELECT 1 FROM game_round r JOIN actor a ON a.room_id=r.room_id WHERE r.id=NEW.round_id AND a.id=NEW.actor_id) OR (NEW.chosen_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM action_input WHERE id=NEW.chosen_id AND point_id=NEW.id AND revision=NEW.revision AND status='PASS')) OR (NEW.status='READY' AND NEW.chosen_id IS NULL)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TRIGGER guard_story_event_insert BEFORE INSERT ON story_event
WHEN NOT EXISTS (SELECT 1 FROM game_round WHERE id=NEW.round_id AND room_id=NEW.room_id)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TRIGGER guard_story_event_update BEFORE UPDATE ON story_event
WHEN NOT EXISTS (SELECT 1 FROM game_round WHERE id=NEW.round_id AND room_id=NEW.room_id)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TRIGGER guard_knowledge_insert BEFORE INSERT ON knowledge
WHEN NOT EXISTS (SELECT 1 FROM actor a JOIN fact f ON a.room_id=f.room_id WHERE a.id=NEW.actor_id AND f.id=NEW.fact_id)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TRIGGER guard_knowledge_update BEFORE UPDATE ON knowledge
WHEN NOT EXISTS (SELECT 1 FROM actor a JOIN fact f ON a.room_id=f.room_id WHERE a.id=NEW.actor_id AND f.id=NEW.fact_id)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TRIGGER guard_script_mark_insert BEFORE INSERT ON script_mark
WHEN NOT EXISTS (SELECT 1 FROM room r JOIN script_rule s ON r.script_id=s.script_id WHERE r.id=NEW.room_id AND s.id=NEW.rule_id)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TRIGGER guard_script_mark_update BEFORE UPDATE ON script_mark
WHEN NOT EXISTS (SELECT 1 FROM room r JOIN script_rule s ON r.script_id=s.script_id WHERE r.id=NEW.room_id AND s.id=NEW.rule_id)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TRIGGER guard_offer_insert BEFORE INSERT ON offer
WHEN NOT EXISTS (SELECT 1 FROM game_round r JOIN actor a ON a.room_id=r.room_id JOIN actor b ON b.room_id=r.room_id WHERE r.id=NEW.round_id AND a.id=NEW.sender_id AND b.id=NEW.receiver_id AND a.id<>b.id)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TRIGGER guard_offer_update BEFORE UPDATE ON offer
WHEN NOT EXISTS (SELECT 1 FROM game_round r JOIN actor a ON a.room_id=r.room_id JOIN actor b ON b.room_id=r.room_id WHERE r.id=NEW.round_id AND a.id=NEW.sender_id AND b.id=NEW.receiver_id AND a.id<>b.id)
BEGIN SELECT RAISE(ABORT,'INVALID_REFERENCE'); END;
CREATE TABLE private_draft (
    id TEXT NOT NULL PRIMARY KEY,
    principal_id TEXT NOT NULL REFERENCES principal(id),
    point_id TEXT NOT NULL REFERENCES action_point(id),
    revision INTEGER NOT NULL CHECK (revision>=1),
    body TEXT NOT NULL,
    updated_ms INTEGER NOT NULL CHECK (updated_ms>=0),
    UNIQUE(principal_id,point_id)
) STRICT;
CREATE TRIGGER final_death_is_terminal BEFORE UPDATE OF life ON actor
WHEN OLD.life='FINAL_DEAD' AND NEW.life!='FINAL_DEAD'
BEGIN SELECT RAISE(ABORT,'FINAL_DEATH'); END;
CREATE TRIGGER ending_frozen BEFORE UPDATE ON ending
WHEN NEW.request_id!=OLD.request_id OR NEW.id!=OLD.id OR NEW.room_id!=OLD.room_id OR NEW.seq!=OLD.seq OR NEW.tick!=OLD.tick OR NEW.rule_id IS NOT OLD.rule_id OR NEW.evidence!=OLD.evidence OR NEW.snapshot_hash!=OLD.snapshot_hash OR (OLD.status='PUBLISHED' AND NEW.status!='PUBLISHED')
BEGIN SELECT RAISE(ABORT,'ENDING_FROZEN'); END;
PRAGMA user_version=1;
COMMIT;
