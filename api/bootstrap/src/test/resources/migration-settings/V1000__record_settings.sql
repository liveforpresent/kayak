-- 마이그레이션이 실행되는 연결의 설정을 남긴다(MigrationSettingsTest).
CREATE TABLE migration_settings AS
SELECT current_setting('statement_timeout') AS statement_timeout, current_setting('lock_timeout') AS lock_timeout;
