package com.ddaypen.subject;

/** 범위 항목을 누가 만들었는지: 직접 입력, 규칙 분석 확정 결과, AI 분석(F5) 확정 결과, 내 AI(수동) 확정 결과 */
public enum ScopeSource {
    MANUAL,
    /** 규칙 기반 메모 분석(AI 없이)을 사용자가 확인해 반영 */
    RULE,
    AI,
    /** "내 AI에 물어보기": 사용자가 고른 AI 채팅 앱의 답을 붙여 넣고 확인해 반영 */
    MY_AI
}
