-- "내 AI에 물어보기"(프롬프트 내보내기 / 결과 가져오기)의 요청 ID.
-- 사용자·대상(메모)에 묶고 만료 시각을 둔다. 성공한 가져오기는 한 번뿐(used_at). 프롬프트·붙여 넣은 원문은 저장하지 않는다.
CREATE TABLE exchange_requests (
    id          VARCHAR(20) PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    kind        VARCHAR(20) NOT NULL,
    target_id   BIGINT      NOT NULL,
    fingerprint VARCHAR(64) NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    used_at     TIMESTAMP WITH TIME ZONE
);
CREATE INDEX idx_exchange_requests_expires ON exchange_requests (expires_at);
