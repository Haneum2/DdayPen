-- 과목 "자신감"을 "학습량"(지금까지 공부한 정도 1~5)으로 이름만 바꾼다. 값과 CHECK 제약은 그대로 남는다.
ALTER TABLE subjects RENAME COLUMN confidence TO study_amount;
