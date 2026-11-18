-- 메모마다 분석 결과와 사용자 확인 여부를 둔다(PRD 섹션 9 단계 A).
-- analysis_status: NONE(분석 전) · ANALYZED(분석됨, 확인 전 — 범위 항목·일정에 반영 안 됨) · CONFIRMED(사용자가 확인해 반영함)
-- analyzed_hash: 분석에 쓴 입력(원문·과목·범위 항목)의 지문. 같으면 AI를 다시 부르지 않고 저장된 결과를 쓴다.
ALTER TABLE important_notes ADD COLUMN analysis_status VARCHAR(12) DEFAULT 'NONE' NOT NULL;
ALTER TABLE important_notes ADD COLUMN analysis_mode VARCHAR(10);
ALTER TABLE important_notes ADD COLUMN analysis_json VARCHAR(20000);
ALTER TABLE important_notes ADD COLUMN analyzed_hash VARCHAR(64);
ALTER TABLE important_notes ADD COLUMN analyzed_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE important_notes ADD COLUMN confirmed_at TIMESTAMP WITH TIME ZONE;
