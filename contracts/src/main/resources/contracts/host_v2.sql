BEGIN IMMEDIATE;
DROP TRIGGER random_launch_room_guard;
CREATE TRIGGER random_launch_room_guard BEFORE UPDATE OF room_id ON random_launch
WHEN NEW.room_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM room JOIN model_job ON model_job.id=NEW.job_id
    WHERE room.id=NEW.room_id AND room.owner_id=NEW.principal_id
      AND room.setup_mode=CASE WHEN model_job.prompt_ver IN ('1','2','3') THEN 'RANDOM_AUTO' ELSE 'STANDARD' END
      AND room.mode=json_extract(NEW.settings,'$.mode')
      AND room.capacity=json_extract(NEW.settings,'$.capacity')
      AND room.min_start=json_extract(NEW.settings,'$.minStart')
      AND room.story_language=json_extract(NEW.settings,'$.storyLanguage')
      AND model_job.state='DONE'
)
BEGIN SELECT RAISE(ABORT,'INVALID_RANDOM_ROOM'); END;
PRAGMA user_version=2;
COMMIT;
