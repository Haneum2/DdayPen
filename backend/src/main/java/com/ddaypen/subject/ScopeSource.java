package com.ddaypen.subject;

/** 범위 항목을 누가 만들었는지: 직접 입력, 규칙 분석 확정 결과, AI 분석(F5) 확정 결과 */
public enum ScopeSource {
    MANUAL,
    /** 규칙 기반 메모 분석(AI 없이)을 사용자가 확인해 반영 */
    RULE,
    AI
}
