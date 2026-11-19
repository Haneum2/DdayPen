-- 학교 API Gateway가 응답에 주는 실제 비용(billing). cost_krw는 기존 칸에 실제 값(없으면 추정 값)을 넣는다
ALTER TABLE ai_usage_logs ADD COLUMN cost_usd NUMERIC(14, 8);
ALTER TABLE ai_usage_logs ADD COLUMN deducted_credit NUMERIC(14, 4);
